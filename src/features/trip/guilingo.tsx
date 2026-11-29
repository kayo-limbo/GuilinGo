"use client";

import { CalendarDays, ChevronDown, ChevronRight, CloudSun, Coins, Flag, Landmark, Lock, MapPin, MapPinned, Mountain, RefreshCw, Route, SquarePen, Trash2, Unlock, UserRound, Users } from "lucide-react";
import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import {
  ApiError, categories, culture, cultureEntry, editTrip, liveMode, placePhotos, places,
  planTrip, refreshWeather, replanTrip, restoreAccount,
  type Account, type CultureEntry, type Event, type Operation, type Place, type Proposal, type Question, type Theme, type TripResult, type Weather,
} from "./api";
import { AccountPanel } from "./account";
import { StaleWorkspace, loadWorkspace, storeWorkspace, type Workspace } from "./storage";
import { TripMap, type NumberedStop } from "./trip-map";
import { HomePreview } from "./home-preview";
import { ActivityEditor } from "./activity-editor";

type View = "home" | "workspace" | "culture" | "account";
type Notice = { text: string; id?: string };
const demoPrompt = "两个人从桂林站出发，玩两天，想看山水、逛古城。";
const interests = ["山水风光", "历史人文", "非遗体验", "地道美食", "轻松休闲"];
const changeNames: Record<string, string> = { kept: "保留", updated: "调整", replaced: "替换", added: "新增", removed: "移除" };
const yuan = (fen: number) => `${fen < 0 ? "−" : ""}¥${(Math.abs(fen) / 100).toLocaleString("zh-CN", { maximumFractionDigits: 2 })}`;
const dateLabel = (date: string) => `${Number(date.slice(5, 7))} 月 ${Number(date.slice(8, 10))} 日`;
const guilinDate = new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Shanghai", year: "numeric", month: "2-digit", day: "2-digit" });

function forecastDateNotice(date: string) {
  const today = guilinDate.format(new Date());
  if (date < today) return "该出行日期已过去，高德天气预报接口仅提供今天和未来 3 天的预报。";
  const forecastStart = new Date(`${date}T00:00:00Z`);
  forecastStart.setUTCDate(forecastStart.getUTCDate() - 3);
  const firstDay = forecastStart.toISOString().slice(0, 10);
  return firstDay > today ? `高德只提供今天和未来 3 天的预报，请于 ${dateLabel(firstDay)}起查看。` : null;
}

function currentView(): View {
  if (location.hash === "#workspace") return "workspace";
  if (location.hash === "#culture") return "culture";
  if (location.hash === "#account") return "account";
  return "home";
}

function Brand() {
  return <a className="brand" href="#home" aria-label="桂途首页">
    <Mountain size={37} strokeWidth={1.5} /><span>桂途 <small>GuilinGo</small></span>
  </a>;
}

export default function GuilinGo() {
  const [view, setView] = useState<View>("home");
  const [account, setAccount] = useState<Account | null>(null);
  const [workspace, setWorkspace] = useState<Workspace | null>(null);
  const [ready, setReady] = useState(false);
  const [prompt, setPrompt] = useState("");
  const [start, setStart] = useState("");
  const [end, setEnd] = useState("");
  const [party, setParty] = useState("");
  const [pace, setPace] = useState("");
  const [budgetInput, setBudgetInput] = useState("");
  const [origin, setOrigin] = useState("");
  const [chosen, setChosen] = useState<string[]>(["山水风光"]);
  const [questions, setQuestions] = useState<Question[]>([]);
  const [originPlaces, setOriginPlaces] = useState<Place[]>([]);
  const [notice, setNotice] = useState<Notice | null>(null);
  const [loadFailed, setLoadFailed] = useState(false);
  const [pending, setPending] = useState<"plan" | "edit" | "weather" | "proposal" | null>(null);
  const [job, setJob] = useState<"weather" | "place" | "delay" | "budget">("weather");
  const [delayMinutes, setDelayMinutes] = useState("30");
  const [remainingBudget, setRemainingBudget] = useState("");
  const [cultureDemo, setCultureDemo] = useState(!liveMode);
  const [dayIndex, setDayIndex] = useState(0);
  const [selected, setSelected] = useState("");
  const [showMap, setShowMap] = useState(false);
  const [showControls, setShowControls] = useState(false);
  const [weather, setWeather] = useState<Weather | null>(null);
  const [proposal, setProposal] = useState<Proposal | null>(null);
  const [theme, setTheme] = useState<Theme | "all">("all");
  const [entries, setEntries] = useState<CultureEntry[]>([]);
  const [culturePlaces, setCulturePlaces] = useState<Place[]>([]);
  const [opened, setOpened] = useState<CultureEntry | null>(null);
  const [cultureState, setCultureState] = useState<"loading" | "ready" | "failed">("loading");
  const channel = useRef<BroadcastChannel | null>(null);

  const result = workspace?.result;
  const activeIndex = Math.min(dayIndex, Math.max((result?.trip.days.length ?? 1) - 1, 0));
  const day = result?.trip.days[activeIndex];
  const offset = result?.trip.days.slice(0, activeIndex).reduce((count, previous) => count + previous.items.length, 0) ?? 0;
  const stops: NumberedStop[] = day?.items.map((item, index) => ({ item, number: offset + index + 1 })) ?? [];
  const current = day?.items.find(item => item.id === selected) ?? day?.items[0];
  const currentPlace = result?.places.find(place => place.id === current?.placeId);
  const region = currentPlace?.region ?? result?.places.find(place => place.id === result.trip.origin.placeId)?.region ?? "guilin_urban";
  const report = weather?.date === day?.date && weather?.region === region
    ? weather : result?.weather.find(report => report.date === day?.date && report.region === region);
  const forecastNotice = day && liveMode && !workspace?.demo ? forecastDateNotice(day.date) : null;
  const condition = forecastNotice ? null : report?.condition;
  const budget = result?.trip.budget;
  const visibleEntries = entries.filter(entry => theme === "all" || theme === entry.theme);

  const openView = (target: View) => {
    location.hash = target;
    setView(target);
    window.scrollTo({ top: 0 });
  };

  useEffect(() => {
    let active = true;
    const syncView = () => { setView(currentView()); window.scrollTo({ top: 0 }); };
    const syncWorkspace = (initial = false) => loadWorkspace().then(data => {
      if (!active) return;
      setWorkspace(data);
      if (initial && data?.prompt) setPrompt(data.prompt);
      if (!initial) setProposal(null);
    }).catch(() => { if (active) setLoadFailed(true); })
      .finally(() => { if (active) setReady(true); });
    syncView();
    void syncWorkspace(true);
    void restoreAccount().then(user => { if (active) setAccount(user); });
    window.addEventListener("hashchange", syncView);
    if (typeof BroadcastChannel !== "undefined") {
      channel.current = new BroadcastChannel("guilingo-workspace");
      channel.current.onmessage = () => void syncWorkspace();
    }
    return () => {
      active = false;
      window.removeEventListener("hashchange", syncView);
      channel.current?.close();
    };
  }, []);

  useEffect(() => {
    if (view !== "culture") return;
    let active = true;
    culture().then(response => {
      if (!active) return;
      setEntries(response.data.entries);
      setCultureDemo(response.warnings.some(warning => warning.code === "DEMO_DATA"));
      setCulturePlaces(response.data.places);
      setCultureState("ready");
    }).catch(() => { if (active) setCultureState("failed"); });
    return () => { active = false; };
  }, [view]);

  const handleError = useCallback(async (error: unknown) => {
    if (error instanceof StaleWorkspace) {
      setWorkspace(await loadWorkspace().catch(() => null));
      setProposal(null);
      setNotice({ text: "行程已在另一标签页更新，请重新操作。" });
    } else if (error instanceof ApiError) {
      setNotice({ text: error.issues?.map(issue => issue.message).join(" ") || error.message, id: error.requestId });
    } else {
      setNotice({ text: "操作未完成，请检查连接或浏览器存储后重试。" });
    }
  }, []);

  async function save(next: TripResult, input: string, demo: boolean) {
    const record: Workspace = { schemaVersion: 1, prompt: input, preferences: next.trip.preferences, result: next, demo };
    await storeWorkspace(record, workspace?.result?.trip);
    setWorkspace(record);
    channel.current?.postMessage("updated");
  }

  async function generate(event?: FormEvent<HTMLFormElement>) {
    event?.preventDefault();
    if (!ready || pending || loadFailed) return;
    const text = event ? prompt.trim() : demoPrompt;
    if (!text) return;
    if (result && !window.confirm("生成的新行程将替换当前已保存行程。继续吗？")) return;
    setPending("plan");
    setNotice(null);
    try {
      const originPlace = originPlaces.find(place => place.id === origin);
      const response = await planTrip({
        prompt: text,
        constraints: event ? {
          startDate: start || undefined, endDate: end || undefined, partySize: party ? Number(party) : undefined,
          origin: originPlace && { placeId: originPlace.id, name: originPlace.name, location: originPlace.location },
          preferences: { interests: chosen, pace: pace || undefined },
          budget: budgetInput ? {
            limitFen: Math.round(Number(budgetInput) * 100),
            includedCategories: ["admission", "local_transport", "food", "experience"],
          } : undefined,
        } : {},
      });
      if (response.data.outcome === "clarification") {
        setQuestions(response.data.questions);
        if (response.data.questions.some(question => question.field === "origin")) setOriginPlaces((await places()).data.places);
        return;
      }
      await save(response.data.result, text, response.warnings.some(issue => issue.code === "DEMO_DATA"));
      setPrompt(text);
      setQuestions([]);
      setProposal(null);
      setDayIndex(0);
      setSelected("");
      setWeather(null);
      openView("workspace");
    } catch (error) { await handleError(error); }
    finally { setPending(null); }
  }

  async function edit(operation: Operation): Promise<boolean> {
    if (!result || pending) return false;
    setPending("edit");
    setNotice(null);
    try {
      const response = await editTrip(result, operation);
      await save(response.data, workspace.prompt, workspace.demo || response.warnings.some(issue => issue.code === "DEMO_DATA"));
      setProposal(null);
      if (operation.type === "add") {
        setOpened(null);
        openView("workspace");
      }
      if (operation.type === "move") {
        setDayIndex(response.data.trip.days.findIndex(day => day.date === operation.targetDate));
        setSelected(operation.itemId);
        setWeather(null);
      }
      return true;
    } catch (error) {
      await handleError(error);
      return false;
    } finally { setPending(null); }
  }

  async function updateWeather() {
    if (!result || !day || pending || forecastNotice) return;
    setPending("weather");
    setNotice(null);
    try {
      const response = await refreshWeather(result, region, day.date);
      const refreshed = response.data.weather[0];
      if (refreshed?.condition) {
        setWeather(refreshed);
      } else {
        setNotice({
          text: `${dateLabel(day.date)}的天气暂时刷新失败。${condition ? "天气卡仍显示上次查询结果。" : "请稍后重试。"}`,
          id: response.requestId,
        });
      }
    } catch (error) { await handleError(error); }
    finally { setPending(null); }
  }

  async function propose() {
    if (!result || !day || pending) return;
    if (job === "place" && (!current || current.locked || current.status !== "planned")) return;
    const delay = Number(delayMinutes);
    if (job === "delay" && (!Number.isInteger(delay) || delay < 1 || delay > 1440)) {
      setNotice({ text: "请输入 1 到 1440 分钟的延误时长。" });
      return;
    }
    const remaining = Math.round(Number(remainingBudget) * 100);
    if (job === "budget" && (!remainingBudget.trim() || !Number.isSafeInteger(remaining) || remaining < 0 || remaining > 2147483647)) {
      setNotice({ text: "请输入有效的剩余预算。" });
      return;
    }
    const event: Event = job === "place" && current ? { type: "place_unavailable", itemId: current.id }
      : job === "delay" ? { type: "delayed", date: day.date, minutes: delay }
        : job === "budget" ? { type: "budget_changed", remainingLimitFen: remaining }
          : { type: "weather_changed", date: day.date, region };
    setPending("proposal");
    setProposal(null);
    setNotice(null);
    try { setProposal((await replanTrip(result, event)).data); }
    catch (error) { await handleError(error); }
    finally { setPending(null); }
  }

  async function accept() {
    if (!workspace?.result || !proposal || pending) return;
    if (proposal.tripId !== workspace.result.trip.id || proposal.baseVersion !== workspace.result.trip.version) {
      await handleError(new StaleWorkspace());
      return;
    }
    setPending("proposal");
    try {
      await save(proposal.candidate, workspace.prompt, workspace.demo);
      setProposal(null);
    } catch (error) { await handleError(error); }
    finally { setPending(null); }
  }

  async function openEntry(entry: CultureEntry) {
    if (!liveMode) { setOpened(entry); return; }
    try {
      const { data } = await cultureEntry(entry.id);
      setOpened(data.entry);
      setCulturePlaces(data.places);
    } catch (error) { await handleError(error); }
  }

  function nameFor(snapshot: TripResult, id: string | null) {
    const item = snapshot.trip.days.flatMap(day => day.items).find(item => item.id === id);
    return item ? snapshot.places.find(place => place.id === item.placeId)?.name ?? item.placeId : null;
  }

  const selectStop = (id: string, scroll = false) => {
    setSelected(id);
    if (scroll && !window.matchMedia("(max-width: 900px)").matches) {
      document.getElementById(`stop-${id}`)?.scrollIntoView({ block: "nearest" });
    }
  };

  return <>
    <header className="topbar">
      <Brand />
      {view === "workspace" && result ? <div className="workspace-title">
        <h1>桂林{result.trip.days.length === 2 ? "两日" : `${result.trip.days.length} 日`}游</h1>
        {workspace.demo && <span className="demo-badge">演示数据</span>}
      </div> : <nav aria-label="主导航">
        <a href="#home" aria-current={view === "home" ? "page" : undefined}><CalendarDays size={19} /> 行程规划</a>
        <a href="#culture" aria-current={view === "culture" ? "page" : undefined}><Landmark size={19} /> 文化探索</a>
      </nav>}
      <div className="header-actions">
        {view === "workspace" && result && <>
          <button type="button" onClick={() => { setShowControls(true); document.getElementById("adjustments")?.scrollIntoView({ block: "nearest" }); }}><SquarePen size={17} /> 调整行程</button>
          <button type="button" className="desktop-map-action" onClick={() => { setShowMap(true); requestAnimationFrame(() => document.getElementById("trip-map")?.scrollIntoView({ block: "nearest" })); }}><MapPin size={17} /> 查看地图</button>
          <a href="#culture"><Landmark size={17} /> 文化探索</a>
        </>}
        {view !== "workspace" && result && <a href="#workspace"><MapPinned size={17} /> 我的行程</a>}
        <button type="button" onClick={() => openView("account")} aria-current={view === "account" ? "page" : undefined}><UserRound size={17} /> {account ? account.username : "登录"}</button>
      </div>
    </header>

    {loadFailed && <div className="feedback" role="alert">浏览器中的行程记录无法读取。
      <button type="button" onClick={async () => {
        if (!window.confirm("清除无法读取的本地行程记录？")) return;
        try { await storeWorkspace(null); setWorkspace(null); setLoadFailed(false); channel.current?.postMessage("updated"); }
        catch (error) { await handleError(error); }
      }}>重置本地记录</button>
    </div>}
    {notice && <div className="feedback" role="alert"><span>{notice.text}{notice.id && <small>请求编号 {notice.id}</small>}</span><button type="button" onClick={() => setNotice(null)} aria-label="关闭提示">×</button></div>}

    {view === "home" && <main><section className="hero">
      <div className="hero-inner">
        <h1>桂林之旅，从这里开始</h1>
        <div className="gold-rule" aria-hidden="true" />
        <form className="planner" onSubmit={generate}>
          <label className="planner-title" htmlFor="trip-prompt">想怎样游桂林？</label>
          <textarea id="trip-prompt" required rows={1} value={prompt} onChange={event => setPrompt(event.target.value)} placeholder={demoPrompt} />
          <div className="planner-actions">
            <div className="planner-fields">
              <details className="field-dropdown" open={questions.some(question => question.field === "startDate" || question.field === "endDate") ? true : undefined}>
                <summary><CalendarDays size={17} /> {start ? dateLabel(start) : "出行时间"} <ChevronDown size={14} /></summary>
                <div className="date-popover">
                  <label>起始日期<input type="date" value={start} onChange={event => { setStart(event.target.value); if (end && end < event.target.value) setEnd(""); }} /></label>
                  <label>结束日期<input type="date" min={start || undefined} value={end} onChange={event => setEnd(event.target.value)} /></label>
                </div>
              </details>
              <label className="field-select"><Users size={17} /><select aria-label="出行人数" value={party} onChange={event => setParty(event.target.value)}>
                <option value="">出行人数</option>{[1, 2, 3, 4, 5, 6, 7, 8].map(number => <option key={number} value={number}>{number} 人</option>)}
              </select><ChevronDown size={14} /></label>
              <label className="field-select"><Flag size={17} /><select aria-label="旅行偏好" value={pace} onChange={event => setPace(event.target.value)}>
                <option value="">旅行偏好</option><option value="relaxed">轻松慢游</option><option value="balanced">张弛有度</option><option value="packed">充实紧凑</option>
              </select><ChevronDown size={14} /></label>
            </div>
            <button className="primary" type="submit" disabled={!ready || !!pending || loadFailed}>{pending === "plan" ? "正在规划" : "开始规划"} <ChevronRight size={20} /></button>
          </div>
          {!!originPlaces.length && <label className="origin-select">出发点<select value={origin} onChange={event => setOrigin(event.target.value)}><option value="">请选择</option>{originPlaces.map(place => <option value={place.id} key={place.id}>{place.name}</option>)}</select></label>}
          {questions.some(question => question.field === "budget") && <label className="origin-select">全团预算（元）<input type="number" min="0" step="0.01" value={budgetInput} onChange={event => setBudgetInput(event.target.value)} /></label>}
          {!!questions.length && <ul className="question-list">{questions.map(question => <li key={question.field}>{question.message}</li>)}</ul>}
          <div className="preferences">{interests.map(interest => <label key={interest}>
            <input type="checkbox" checked={chosen.includes(interest)} onChange={event => setChosen(event.target.checked ? [...chosen, interest] : chosen.filter(value => value !== interest))} />{interest}
          </label>)}</div>
        </form>
        <div className="theme-grid" aria-label="文化主题">{categories.map(category => <a key={category.id} href="#culture" className="theme-tile" data-theme={category.id} onClick={() => { setTheme(category.id); setOpened(null); }}>
          <span className="tile-image" style={{ backgroundImage: `url(${category.image})` }} />
          <span className="tile-name">{category.label} <ChevronRight size={23} /></span>
        </a>)}</div>
      </div>
    </section>
      <HomePreview brand={<Brand />} onOpen={liveMode ? undefined : () => void generate()} disabled={!ready || !!pending || loadFailed} />
    </main>}

    {view === "workspace" && (!result ? <main className="empty-view"><MapPinned size={42} /><h1>还没有已保存的行程</h1><a className="primary" href="#home">开始规划</a></main> :
      <main className={`workspace ${showMap ? "map-visible" : ""}`}>
        <aside className="itinerary" aria-label="行程时间轴">
          <div className="day-tabs">{result.trip.days.map((day, index) => <button key={day.date} type="button" aria-pressed={activeIndex === index}
            onClick={() => { setDayIndex(index); setSelected(""); setWeather(null); }}>
            第{index + 1}天
          </button>)}</div>
          <div className="itinerary-meta"><span>{day && dateLabel(day.date)}</span><span><Users size={15} /> {result.trip.partySize} 人</span></div>
          <button type="button" className="mobile-toggle secondary" onClick={() => setShowMap(!showMap)}>{showMap ? "收起地图" : "查看地图"}</button>
          {stops.length === 0 && <p className="muted">当天暂无安排。</p>}
          <ol className="timeline">{stops.map(({ item }) => {
            const place = result.places.find(place => place.id === item.placeId);
            const photo = placePhotos[item.placeId];
            return <li className={current?.id === item.id ? "selected" : ""} key={item.id} id={`stop-${item.id}`}>
              <button type="button" aria-pressed={current?.id === item.id} className="stop-card" onClick={() => selectStop(item.id)}>
                <time dateTime={item.startsAt}>{item.startsAt.slice(11, 16)}</time><span className="timeline-dot" />
                <span className="stop-photo" style={photo ? { backgroundImage: `url(${photo})` } : undefined}>{!photo && <MapPin size={18} />}</span>
                <span className="stop-copy"><strong>{place?.name ?? item.placeId} {item.locked && <Lock aria-label="已锁定" size={15} />}</strong><small>{item.reason}</small></span>
                <ChevronRight size={16} />
              </button>
              {current?.id === item.id && <div className="stop-tools">
                <span>{item.incomingLeg?.durationMinutes == null ? "路线待确认" : `交通约 ${item.incomingLeg.durationMinutes} 分钟`}</span>
                <button type="button" disabled={!!pending} onClick={() => void edit({ type: "set_lock", itemId: item.id, locked: !item.locked })}>
                  {item.locked ? <Unlock size={15} /> : <Lock size={15} />}{item.locked ? "解锁" : "锁定"}
                </button>
                {!item.locked && item.status === "planned" && <button type="button" disabled={!!pending}
                  onClick={() => { if (window.confirm(`移除${place?.name ?? "该活动"}？`)) void edit({ type: "remove", itemId: item.id }); }} aria-label="移除活动"><Trash2 size={15} /></button>}
              </div>}
              {liveMode && day && current?.id === item.id && <ActivityEditor key={item.id} item={item} date={day.date}
                result={result} busy={!!pending} onEdit={edit} />}
            </li>;
          })}</ol>
          {budget && <div className="budget"><Coins size={20} /><div><strong>费用估算　{yuan(budget.knownTotalFen)}</strong>
            <small>{budget.hasUnknownCosts ? "另有费用待确认 · " : ""}不含住宿及往返大交通</small></div></div>}
        </aside>
        <TripMap stops={stops} result={result} selected={current?.id ?? ""} onSelect={id => selectStop(id, true)}
          enableAmap={liveMode && !workspace.demo} />
        <aside className="workspace-aside" aria-label="天气和行程调整">
          <section className="panel weather-panel"><CloudSun size={35} strokeWidth={1.5} /><div>
            <h2>{region === "yangshuo" ? "阳朔天气" : "桂林天气"} {day && <small>{dateLabel(day.date)}</small>}</h2>
            {condition?.tempMinC != null && condition.tempMaxC != null && <strong>{`${condition.tempMinC}°C ~ ${condition.tempMaxC}°C`}</strong>}
            <p>{condition?.text ?? forecastNotice ?? "暂未获取到当天预报，可刷新重试。"}{condition && report?.source && <small className="weather-source">来源：{report.source}</small>}</p>
          </div><button type="button" className="icon-button" aria-label="刷新天气" disabled={!!pending || !!forecastNotice} onClick={() => void updateWeather()}><RefreshCw size={17} /></button></section>

          <section className="panel adjust" id="adjustments">
            <h2>调整提案</h2>
            {proposal ? <>
              <p className="proposal-reason">{proposal.reason}</p>
              <ul className="changes">{proposal.changes.map((change, index) => <li key={`${change.beforeItemId}-${change.afterItemId}-${index}`}>
                <b>{changeNames[change.kind] ?? change.kind}</b>
                {[nameFor(result, change.beforeItemId), nameFor(proposal.candidate, change.afterItemId)].filter(Boolean).filter((name, i, names) => names.indexOf(name) === i).join(" → ") || change.reason}
              </li>)}</ul>
              <p className="delta">费用变化 {yuan(proposal.summaryDelta.knownCostDeltaFen)} · 交通变化 {proposal.summaryDelta.knownTravelDeltaMinutes} 分钟</p>
              {(proposal.summaryDelta.hasUnknownCosts || proposal.summaryDelta.hasUnknownTravel) && <small className="muted">变化仅基于已知数据</small>}
              <div className="proposal-actions"><button className="primary" disabled={!!pending} onClick={() => void accept()}>接受调整</button>
                <button className="secondary" disabled={!!pending} onClick={() => setProposal(null)}>保留原行程</button></div>
            </> : <>
              <p className="proposal-reason">{current?.locked ? `${currentPlace?.name ?? "当前活动"}已锁定，需要解锁后才能修改该活动。` : "天气、延误或景点不可用时，可以先预览调整，再决定是否应用。"}</p>
              {showControls && <label className="adjust-select">调整原因<select value={job} onChange={event => setJob(event.target.value as typeof job)}>
                <option value="weather">{liveMode ? "天气变化" : "模拟降雨"}</option><option value="delay">延误</option>
                <option value="place" disabled={!current || current.locked || current.status !== "planned"}>当前景点不可用</option>
                {liveMode && <option value="budget">降低剩余预算</option>}
              </select></label>}
              {showControls && job === "delay" && <label className="adjust-select">延误分钟
                <input type="number" min="1" max="1440" step="1" value={delayMinutes} onChange={event => setDelayMinutes(event.target.value)} />
              </label>}
              {showControls && job === "budget" && <label className="adjust-select">剩余预算（元）
                <input type="number" min="0" step="0.01" value={remainingBudget} onChange={event => setRemainingBudget(event.target.value)} />
              </label>}
              <button className="primary" disabled={!!pending || (showControls && job === "place" && (!current || current.locked || current.status !== "planned"))} onClick={() => showControls ? void propose() : setShowControls(true)}>{pending === "proposal" ? "正在计算" : showControls ? "生成调整方案" : "调整行程"}</button>
            </>}
          </section>
          {!!result.issues.length && <section className="panel diagnostics"><h2>行程提示</h2><ul>{result.issues.filter(issue => !issue.itemIds.length || issue.itemIds.some(id => day?.items.some(item => item.id === id))).map((issue, index) =>
            <li key={`${issue.code}-${index}`} data-severity={issue.severity}>{issue.message}</li>)}</ul></section>}
          {!!result.toolRuns.length && <details className="panel tools"><summary><Route size={16} /> 查询记录</summary>
            <ul>{result.toolRuns.map((tool, index) => <li key={`${tool.tool}-${index}`}>{tool.message}</li>)}</ul></details>}
        </aside>
      </main>)}

    {view === "account" && <AccountPanel user={account} onChange={setAccount} onSuccess={() => openView("home")} />}

    {view === "culture" && <main className="culture">
      <div className="culture-heading"><h1>桂林文化探索</h1>{cultureDemo && <span className="demo-badge">演示数据</span>}</div>
      <div className="culture-filters" aria-label="文化主题">
        <button aria-pressed={theme === "all"} onClick={() => { setTheme("all"); setOpened(null); }}>全部</button>
        {categories.map(category => <button key={category.id} aria-pressed={theme === category.id} onClick={() => { setTheme(category.id); setOpened(null); }}>{category.label}</button>)}
      </div>
      {cultureState === "loading" && <p role="status">正在加载文化条目…</p>}
      {cultureState === "failed" && <p role="alert">文化服务暂不可用。</p>}
      {cultureState === "ready" && !visibleEntries.length && <p>这个主题暂无条目。</p>}
      <div className={`culture-content${visibleEntries.length === 1 ? " culture-feature" : ""}${opened ? " has-detail" : ""}`}>
      <div className="culture-grid">{visibleEntries.map(entry => {
        const category = categories.find(category => category.id === entry.theme);
        return <article className="culture-card" key={entry.id}><button type="button" onClick={() => void openEntry(entry)}>
          <div className="culture-image" style={{ backgroundImage: `url(${entry.image?.url ?? category?.image})` }} />
          <span className="culture-copy"><strong>{entry.title}</strong><span>{entry.summary}</span><span className="culture-link">查看详情 <ChevronRight size={15} /></span></span>
        </button></article>;
      })}</div>
      {opened && <section className="culture-detail"><h2>{opened.title}</h2><p>{opened.story}</p><p>{opened.experience}</p>
        {!!opened.sources.length && <ul>{opened.sources.map(source => <li key={source.id}><a href={/^https?:\/\//i.test(source.url) ? source.url : undefined} target="_blank" rel="noreferrer">{source.title}</a></li>)}</ul>}
        {opened.placeIds.map(id => {
          const place = culturePlaces.find(place => place.id === id);
          return place && (result && day ? <button key={id} type="button" className="primary" disabled={!!pending}
            onClick={() => void edit({ type: "add", placeId: id, targetDate: day.date, beforeItemId: null })}>将{place.name}加入第{activeIndex + 1}天</button>
            : <a className="secondary" href="#home" key={id}>先创建行程</a>);
        })}
      </section>}
      </div>
    </main>}
    <footer className="footer">
      <a href="#home">桂途 GuilinGo</a>
      <details><summary>图片来源</summary>
        <a href="https://commons.wikimedia.org/wiki/File:Li_River_and_mountains_in_Yangshuo_County,_Guilin40.jpg">漓江 · Huangdan2060 · CC0</a>
        <a href="https://commons.wikimedia.org/wiki/File:Elephant_Trunk_Hill,_Guilin.jpg">象鼻山 · 螺钉 · CC BY-SA 3.0</a>
        <a href="https://commons.wikimedia.org/wiki/File:Jingjiang_Princes_City_89813-Guilin_%2849040806076%29.jpg">靖江王城 · xiquinhosilva · CC BY 2.0</a>
        <a href="https://commons.wikimedia.org/wiki/File:Guilin_mifan.jpg">桂林米粉 · Popo le Chien · CC0</a>
        <span>实景照片已转为 WebP，按页面布局裁切显示。首页漓江背景、织锦及路线底图由 AI 生成。</span>
      </details>
    </footer>
  </>;
}
