"use client";

import { ChevronRight, CloudSun, MapPin, SquarePen, Umbrella } from "lucide-react";
import { useState, type ReactNode } from "react";
import { demoTripSample, liveMode, placePhotos } from "./api";
import { TripMap } from "./trip-map";

export function HomePreview({ brand, onOpen, disabled }: {
  brand: ReactNode;
  onOpen?: () => void;
  disabled: boolean;
}) {
  const [dayIndex, setDayIndex] = useState(0);
  const [selected, setSelected] = useState("");
  const [showProposal, setShowProposal] = useState(true);
  const { trip, places, weather } = demoTripSample;
  const day = trip.days[dayIndex];
  const offset = trip.days.slice(0, dayIndex).reduce((total, day) => total + day.items.length, 0);
  const stops = day.items.map((item, index) => ({ item, number: offset + index + 1 }));
  const active = selected || day.items[0]?.id || "";
  const outdoor = day.items.find(item => !item.locked);
  const outdoorPlace = places.find(place => place.id === outdoor?.placeId);
  const forecast = weather.find(report => report.date === day.date)?.condition;
  const knownCost = trip.budget.knownTotalFen / 100;

  return <section className="home-preview" aria-labelledby="home-preview-title">
    <div className="topbar preview-header">
      {brand}
      <div className="workspace-title">
        <h2 id="home-preview-title">桂林两日游</h2>
        <span className="demo-badge">行程示例</span>
      </div>
      <div className="header-actions">
        {onOpen && <button type="button" disabled={disabled} onClick={onOpen}><SquarePen size={17} /> 查看两日游示例</button>}
        <button type="button" onClick={() => document.getElementById("trip-map")?.scrollIntoView({ block: "nearest" })}><MapPin size={17} /> 查看地图</button>
      </div>
    </div>
    <div className="workspace preview-workspace">
      <div className="itinerary" aria-label="示例行程">
        <div className="day-tabs">{trip.days.map((day, index) =>
          <button type="button" key={day.date} aria-pressed={dayIndex === index} onClick={() => {
            setDayIndex(index);
            setSelected("");
            setShowProposal(true);
          }}>第{index + 1}天</button>
        )}</div>
        <ol className="timeline">{stops.map(({ item }) => {
          const place = places.find(place => place.id === item.placeId);
          const photo = placePhotos[item.placeId];
          return <li className={active === item.id ? "selected" : ""} key={item.id}>
            <button className="stop-card" type="button" aria-pressed={active === item.id} onClick={() => setSelected(item.id)}>
              <time dateTime={item.startsAt}>{item.startsAt.slice(11, 16)}</time>
              <span className="timeline-dot" />
              <span className="stop-photo" style={photo ? { backgroundImage: `url(${photo})` } : undefined}>{!photo && <MapPin size={18} />}</span>
              <span className="stop-copy"><strong>{place?.name ?? item.placeId}{item.locked && <span className="preview-lock">已锁定</span>}</strong><small>{place?.tags.slice(0, 2).join(" · ")}</small></span>
              <ChevronRight size={16} />
            </button>
          </li>;
        })}</ol>
        <div className="preview-budget">费用估算 <strong>¥{knownCost.toLocaleString("zh-CN")}</strong><small>{trip.budget.hasUnknownCosts && "另有费用待确认"}</small></div>
      </div>
      <TripMap stops={stops} result={demoTripSample} selected={active} onSelect={setSelected} />
      <div className="workspace-aside">
        <div className="panel weather-panel preview-weather">
          <CloudSun size={35} strokeWidth={1.4} />
          <div><h2>{dayIndex ? "阳朔天气" : "桂林天气"}</h2>
            {liveMode ? <p>生成行程后，按出行日期查询天气。</p> : <>
              <strong>{forecast?.tempMinC != null && forecast.tempMaxC != null ? `${forecast.tempMinC}°C ~ ${forecast.tempMaxC}°C` : "预报待确认"}</strong>
              <p>{forecast?.text ?? "暂无预报"}</p>
            </>}</div>
          <Umbrella size={25} strokeWidth={1.4} />
        </div>
        <div className="panel adjust preview-adjust">
          <h2>修改提案</h2>
          {liveMode ? <p>生成行程后，可预览调整方案，再决定是否应用。</p> : showProposal && outdoorPlace ? <>
            <p className="proposal-reason">模拟降雨 · {outdoorPlace.name}的到访安排可能受影响</p>
            <p>建议留出机动时间，优先保留锁定活动。可进入工作台查看调整前后的差异。</p>
            <div className="proposal-actions">
              {onOpen && <button type="button" className="primary" disabled={disabled} onClick={onOpen}>打开工作台</button>}
              <button type="button" className="secondary" onClick={() => setShowProposal(false)}>保留原行程</button>
            </div>
          </> : <p className="proposal-reason">当前展示原行程。</p>}
        </div>
      </div>
    </div>
  </section>;
}
