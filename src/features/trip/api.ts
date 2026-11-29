import fixture from "./sample-plan.json";

export type Point = { lng: number; lat: number };
export type Region = "guilin_urban" | "yangshuo";
export type Theme = "landscape" | "history" | "heritage" | "food";
type Source = { id: string; title: string; publisher: string; url: string; checkedOn: string };
export type Place = { id: string; name: string; region: Region; location: Point; tags: string[]; suggestedStayMinutes?: number };
export type Issue = { code: string; message: string; severity: "blocking" | "pending" | "warning"; itemIds: string[] };
export type Item = {
  id: string; placeId: string; startsAt: string; stayMinutes: number;
  incomingLeg: { durationMinutes: number | null; path: Point[]; status: string; source?: string | null } | null;
  costs: { category: string; amountFen: number | null }[];
  opening: { status: string; source: string | null; fetchedAt: string | null };
  status: "planned" | "in_progress" | "completed"; locked: boolean;
  reason: string; cultureTags: string[]; sources: Source[];
};
type Preferences = { interests: string[]; transportMode: string; pace: string };
export type Day = { date: string; items: Item[] };
export type Trip = {
  id: string; version: number; startDate: string; endDate: string; partySize: number;
  origin: { placeId: string | null; name: string; location: Point };
  preferences: Preferences;
  budget: { limitFen: number | null; includedCategories: string[]; spentOutsidePlanFen: number; remainingLimitFen: number | null; knownTotalFen: number; knownRemainingFen: number | null; hasUnknownCosts: boolean };
  days: Day[]; updatedAt: string;
};
export type Weather = {
  region: Region; date: string;
  condition: { text: string; tempMinC: number | null; tempMaxC: number | null; precipProbabilityPercent: number | null } | null;
  source: string | null; fetchedAt: string; status: string;
};
type ToolRun = { tool: string; status: string; message: string; durationMs: number };
export type TripResult = { trip: Trip; places: Place[]; issues: Issue[]; weather: Weather[]; toolRuns: ToolRun[] };
export type CultureEntry = {
  id: string; theme: Theme; title: string; summary: string; story: string; experience: string;
  image: { url: string; alt: string; credit: string; license: string } | null;
  placeIds: string[]; sources: Source[];
};
type Success<T> = { requestId: string; data: T; warnings: Issue[] };
type Failure = { requestId: string; error: { message: string; code: string; details?: { issues?: Issue[] } } };
export type Question = { field: string; message: string };
export type PlanInput = {
  prompt: string;
  constraints: { startDate?: string; endDate?: string; partySize?: number; origin?: Trip["origin"]; preferences?: Partial<Preferences>; budget?: { limitFen: number; includedCategories: string[] } };
};
type Plan = { outcome: "planned"; result: TripResult } | { outcome: "clarification"; questions: Question[] };
export type Operation =
  | { type: "set_lock"; itemId: string; locked: boolean }
  | { type: "remove"; itemId: string }
  | { type: "replace"; itemId: string; placeId: string }
  | { type: "move"; itemId: string; targetDate: string; beforeItemId: string | null }
  | { type: "set_status"; itemId: string; status: "in_progress" | "completed" }
  | { type: "add"; placeId: string; targetDate: string; beforeItemId: null };
export type Event =
  | { type: "place_unavailable"; itemId: string }
  | { type: "weather_changed"; region: Region; date: string }
  | { type: "delayed"; date: string; minutes: number }
  | { type: "budget_changed"; remainingLimitFen: number };
export type Proposal = {
  id: string; tripId: string; baseVersion: number; event: Event; reason: string;
  changes: { kind: string; beforeItemId: string | null; afterItemId: string | null; reason: string }[];
  candidate: TripResult;
  summaryDelta: { knownCostDeltaFen: number; knownTravelDeltaMinutes: number; hasUnknownCosts: boolean; hasUnknownTravel: boolean };
};

export const liveMode = process.env.NEXT_PUBLIC_GUILINGO_API_MODE === "live";
const sample = fixture.data.result as TripResult;
export { sample as demoTripSample };
const demoWarning = fixture.warnings as Issue[];
const timeZone = "Asia/Shanghai";

export class ApiError extends Error {
  constructor(message: string, readonly requestId?: string, readonly issues?: Issue[]) { super(message); }
}

async function request<T>(path: string, body?: unknown, token?: string | null, method?: "GET" | "POST"): Promise<Success<T>> {
  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (token) headers.Authorization = `Bearer ${token}`;
  const response = await fetch(`/api/v1/${path}`, {
    method: method ?? (body === undefined ? "GET" : "POST"),
    headers: Object.keys(headers).length ? headers : undefined,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const payload: Success<T> | Failure | null = await response.json().catch(() => null);
  if (payload && "error" in payload) throw new ApiError(payload.error.message, payload.requestId, payload.error.details?.issues);
  if (!response.ok || !payload || !Array.isArray(payload.warnings) || !("data" in payload)) {
    throw new ApiError("后端暂不可用，请稍后重试。");
  }
  return payload;
}

export type Account = { id: string; username: string; createdAt: string };
type AuthSession = { token: string; user: Account };
const sessionKey = "guilingo.session";

export function readSession(): AuthSession | null {
  if (typeof localStorage === "undefined") return null;
  try {
    const value = JSON.parse(localStorage.getItem(sessionKey) ?? "null") as AuthSession | null;
    if (value && typeof value.token === "string" && typeof value.user?.username === "string") return value;
  } catch { /* 本地记录损坏时按未登录处理。 */ }
  return null;
}

function writeSession(session: AuthSession | null) {
  if (session) localStorage.setItem(sessionKey, JSON.stringify(session));
  else localStorage.removeItem(sessionKey);
}

function requireLive() {
  if (!liveMode) throw new ApiError("登录需要连接后端。");
}

export async function registerAccount(username: string, password: string) {
  requireLive();
  const { data } = await request<AuthSession>("auth/register", { username, password });
  writeSession(data);
  return data.user;
}

export async function loginAccount(username: string, password: string) {
  requireLive();
  const { data } = await request<AuthSession>("auth/login", { username, password });
  writeSession(data);
  return data.user;
}

export async function restoreAccount() {
  const session = readSession();
  if (!session || !liveMode) return null;
  try {
    const { data } = await request<{ user: Account }>("auth/me", undefined, session.token);
    writeSession({ token: session.token, user: data.user });
    return data.user;
  } catch {
    writeSession(null);
    return null;
  }
}

export async function logoutAccount() {
  const session = readSession();
  if (session && liveMode) await request("auth/logout", undefined, session.token, "POST").catch(() => undefined);
  writeSession(null);
}

function demo<T>(data: T): Success<T> {
  return { data, warnings: demoWarning, requestId: "req_frontend_demo" };
}

function dateOffset(date: string, offset: number) {
  const value = new Date(`${date}T00:00:00Z`);
  value.setUTCDate(value.getUTCDate() + offset);
  return value.toISOString().slice(0, 10);
}

function localTime(value: Date) {
  return new Intl.DateTimeFormat("sv-SE", { timeZone, dateStyle: "short", timeStyle: "medium" })
    .format(value).replace(" ", "T") + "+08:00";
}

function calculateBudget(result: TripResult) {
  const budget = result.trip.budget;
  const costs = result.trip.days.flatMap(day => day.items.flatMap(item => item.costs));
  const included = costs.filter(cost => budget.includedCategories.includes(cost.category));
  budget.knownTotalFen = budget.spentOutsidePlanFen + included.reduce((sum, cost) => sum + (cost.amountFen ?? 0), 0);
  budget.hasUnknownCosts = included.some(cost => cost.amountFen === null);
}

export function planTrip(input: PlanInput): Promise<Success<Plan>> {
  if (liveMode) return request("trips/plan", input);
  const result = structuredClone(sample);
  const { trip } = result;
  const { constraints } = input;
  const start = constraints.startDate || trip.startDate;
  const end = constraints.endDate || dateOffset(start, 1);
  if (end < start || end > dateOffset(start, 6)) {
    return Promise.resolve(demo({ outcome: "clarification", questions: [{ field: "endDate", message: "请选择起始日期后 7 天以内的结束日期。" }] }));
  }
  trip.id = crypto.randomUUID();
  trip.partySize = constraints.partySize ?? trip.partySize;
  trip.startDate = start;
  trip.endDate = end;
  trip.updatedAt = localTime(new Date());
  trip.preferences = { ...trip.preferences, ...constraints.preferences };
  if (constraints.origin) trip.origin = constraints.origin;
  if (constraints.budget) Object.assign(trip.budget, constraints.budget);
  trip.days = Array.from({ length: Math.round((Date.parse(end) - Date.parse(start)) / 86400000) + 1 }, (_, index) => {
    const date = dateOffset(start, index);
    const items = (trip.days[index]?.items ?? []).map(item => ({
      ...item, startsAt: date + item.startsAt.slice(10),
      costs: item.costs.map(cost => ({
        ...cost, amountFen: cost.amountFen !== null && cost.category === "admission"
          ? Math.round(cost.amountFen * trip.partySize / sample.trip.partySize) : cost.amountFen,
      })),
    }));
    return { date, items };
  });
  if (constraints.origin && constraints.origin.placeId !== sample.trip.origin.placeId) {
    const first = trip.days[0]?.items[0];
    if (first) first.incomingLeg = null;
  }
  const itemIds = new Set(trip.days.flatMap(day => day.items.map(item => item.id)));
  result.issues = result.issues.filter(issue => !issue.itemIds.length || issue.itemIds.some(id => itemIds.has(id)));
  result.weather = result.weather.slice(0, trip.days.length).map((weather, index) => ({ ...weather, date: dateOffset(start, index) }));
  calculateBudget(result);
  return Promise.resolve(demo({ outcome: "planned", result }));
}

export const categories: { id: Theme; label: string; image: string; title: string; summary: string }[] = [
  { id: "landscape", label: "山水", image: "/photos/elephant-hill.webp", title: "象鼻山", summary: "走到漓江与桃花江交汇处，看看桂林最熟悉的山形。" },
  { id: "history", label: "历史", image: "/photos/jingjiang.webp", title: "靖江王城", summary: "从城门走到独秀峰，沿着王城的轴线读桂林的历史。" },
  { id: "heritage", label: "非遗", image: "/photos/heritage.webp", title: "桂林非遗", summary: "从织锦的纹样入手，认识广西的传统手艺和地方文化。" },
  { id: "food", label: "美食", image: "/photos/rice-noodles.webp", title: "桂林米粉", summary: "从卤水、锅烧和配菜，认识桂林街巷里的日常味道。" },
];

export const placePhotos: Record<string, string> = {
  place_elephant_hill: categories[0].image,
  place_jingjiang: categories[1].image,
};

const localEntries: CultureEntry[] = categories.map(category => ({
  id: `demo_${category.id}`, theme: category.id, title: category.title, summary: category.summary, story: category.summary,
  experience: category.id === "food" ? "到当地米粉店了解干拌卤菜粉的做法。" : category.id === "heritage" ? "观察经纬线与纹样的对应关系。" : "预留步行和停留时间，按实地开放信息安排到访。",
  placeIds: category.id === "landscape" ? ["place_elephant_hill"] : category.id === "history" ? ["place_jingjiang"] : [],
  image: null, sources: [],
}));

export const places = () => liveMode ? request<{ places: Place[] }>("places") : Promise.resolve(demo({ places: sample.places }));
export const culture = () => liveMode ? request<{ entries: CultureEntry[]; places: Place[] }>("culture") : Promise.resolve(demo({ entries: localEntries, places: sample.places }));
export const cultureEntry = (entryId: string) => request<{ entry: CultureEntry; places: Place[] }>(`culture/${encodeURIComponent(entryId)}`);

export function editTrip(result: TripResult, operation: Operation): Promise<Success<TripResult>> {
  const { trip } = result;
  if (liveMode) return request("trips/edit", { trip, baseVersion: trip.version, operation });
  if (operation.type === "replace" || operation.type === "move" || operation.type === "set_status") {
    return Promise.reject(new ApiError("此操作需要连接后端。"));
  }
  const candidate = structuredClone(result);
  if (operation.type === "add") {
    const day = candidate.trip.days.find(day => day.date === operation.targetDate);
    const template = sample.trip.days.flatMap(day => day.items).find(item => item.placeId === operation.placeId);
    if (!day || !template) return Promise.reject(new ApiError("演示数据中没有这处地点。"));
    const previous = day.items.at(-1);
    const start = previous
      ? localTime(new Date(Date.parse(previous.startsAt) + (previous.stayMinutes + 30) * 60000))
      : `${day.date}T09:00:00+08:00`;
    if (!start.startsWith(day.date)) return Promise.reject(new ApiError("这一天已没有可用时间。"));
    if (!candidate.places.some(place => place.id === template.placeId)) {
      const place = sample.places.find(place => place.id === template.placeId);
      if (place) candidate.places.push(place);
    }
    const item: Item = {
      ...structuredClone(template), id: crypto.randomUUID(), startsAt: start, incomingLeg: null,
      locked: false, status: "planned", reason: "从文化探索加入的到访安排。",
      costs: template.costs.map(cost => cost.category === "local_transport" ? { ...cost, amountFen: null } : cost),
    };
    day.items.push(item);
    candidate.issues.push({ code: "ROUTE_UNKNOWN", message: "新增活动的交通路线待确认。", severity: "pending", itemIds: [item.id] });
  } else {
    const day = candidate.trip.days.find(day => day.items.some(item => item.id === operation.itemId));
    const index = day?.items.findIndex(item => item.id === operation.itemId) ?? -1;
    const item = day?.items[index];
    if (!day || !item) return Promise.reject(new ApiError("该活动已经不可用。"));
    if (operation.type === "set_lock") item.locked = operation.locked;
    else {
      if (item.locked || item.status !== "planned") return Promise.reject(new ApiError("该活动受保护，请先检查锁定状态。"));
      day.items.splice(index, 1);
      candidate.issues = candidate.issues.filter(issue => !issue.itemIds.includes(item.id));
      const next = day.items[index];
      if (next) {
        next.incomingLeg = null;
        next.costs = next.costs.map(cost => cost.category === "local_transport" ? { ...cost, amountFen: null } : cost);
        if (!candidate.issues.some(issue => issue.code === "ROUTE_UNKNOWN" && issue.itemIds.includes(next.id))) {
          candidate.issues.push({ code: "ROUTE_UNKNOWN", message: "活动移除后的交通路线待确认。", severity: "pending", itemIds: [next.id] });
        }
      }
    }
  }
  candidate.trip.updatedAt = localTime(new Date());
  candidate.trip.version++;
  calculateBudget(candidate);
  return Promise.resolve(demo(candidate));
}

export async function replanTrip(result: TripResult, event: Event): Promise<Success<Proposal>> {
  const { trip } = result;
  if (liveMode) return request("trips/replan", { trip, baseVersion: trip.version, event });
  if (event.type === "budget_changed") throw new ApiError("预算调整需要连接后端。");
  const candidate = structuredClone(result);
  const items = candidate.trip.days.flatMap(day => day.items);
  const affectedDay = event.type !== "place_unavailable" ? candidate.trip.days.find(day => day.date === event.date) : undefined;
  let changes: Proposal["changes"];
  let reason: string;
  if (event.type === "delayed") {
    const planned = affectedDay?.items.filter(item => item.status === "planned") ?? [];
    if (!planned.length) throw new ApiError("当天没有可调整的活动。");
    if (planned.some(item => item.locked)) throw new ApiError("当天有锁定项，本次延误调整无法应用。请先检查锁定状态。");
    for (const item of planned) {
      const start = localTime(new Date(Date.parse(item.startsAt) + event.minutes * 60000));
      if (!start.startsWith(event.date)) throw new ApiError("延误后活动超出当天。");
      item.startsAt = start;
    }
    reason = `演示行程顺延 ${event.minutes} 分钟。`;
    changes = planned.map(item => ({ kind: "updated", beforeItemId: item.id, afterItemId: item.id, reason: "开始时间顺延" }));
  } else {
    const target = event.type === "place_unavailable"
      ? items.find(item => item.id === event.itemId)
      : affectedDay?.items.find(item => item.status === "planned" && !item.locked);
    if (!target) throw new ApiError("没有可调整的活动。");
    if (target.locked || target.status !== "planned") throw new ApiError("该活动受保护，请先检查锁定状态。");
    const edited = await editTrip(result, { type: "remove", itemId: target.id });
    Object.assign(candidate, edited.data);
    reason = event.type === "weather_changed" ? "模拟降雨，移除当日一项活动以留出机动时间。" : "地点暂不可用，移除本次到访并保留其他活动。";
    changes = [{ kind: "removed", beforeItemId: target.id, afterItemId: null, reason }];
  }
  candidate.trip.version = trip.version + 1;
  candidate.trip.updatedAt = localTime(new Date());
  const travel = (snapshot: TripResult) => snapshot.trip.days.flatMap(day => day.items).reduce((sum, item) => sum + (item.incomingLeg?.durationMinutes ?? 0), 0);
  return demo({
    id: crypto.randomUUID(), tripId: trip.id, baseVersion: trip.version, event, reason, changes, candidate,
    summaryDelta: {
      knownCostDeltaFen: candidate.trip.budget.knownTotalFen - trip.budget.knownTotalFen,
      knownTravelDeltaMinutes: travel(candidate) - travel(result),
      hasUnknownCosts: trip.budget.hasUnknownCosts || candidate.trip.budget.hasUnknownCosts,
      hasUnknownTravel: [result, candidate].some(snapshot => snapshot.trip.days.some(day => day.items.some(item => item.incomingLeg?.durationMinutes == null))),
    },
  });
}

export function refreshWeather(result: TripResult, region: Region, date: string) {
  return liveMode
    ? request<{ weather: Weather[]; toolRuns: ToolRun[] }>("weather/refresh", { region, fromDate: date, toDate: date })
    : Promise.resolve(demo({ weather: result.weather.filter(report => report.date === date && report.region === region), toolRuns: result.toolRuns }));
}
