"use client";

import { useState } from "react";
import { places, type Operation, type Place, type TripResult } from "./api";

type Trip = TripResult["trip"];
type Activity = Trip["days"][number]["items"][number];

export function ActivityEditor({ item, date, result, busy, onEdit }: {
  item: Activity;
  date: string;
  result: TripResult;
  busy: boolean;
  onEdit: (operation: Operation) => Promise<boolean>;
}) {
  const [mode, setMode] = useState<"replace" | "move" | null>(null);
  const [catalog, setCatalog] = useState<Place[]>([]);
  const [loadState, setLoadState] = useState<"idle" | "loading" | "loaded" | "failed">("idle");
  const [replacement, setReplacement] = useState("");
  const [targetDate, setTargetDate] = useState(date);
  const [before, setBefore] = useState("");
  const place = new Map(result.places.map(entry => [entry.id, entry.name]));
  const targets = result.trip.days.find(day => day.date === targetDate)?.items.filter(entry => entry.id !== item.id) ?? [];
  const editable = !item.locked && item.status === "planned";
  const status = item.status === "completed" ? "已完成" : item.status === "in_progress" ? "进行中" : "待游览";

  async function showReplacements() {
    setMode("replace");
    if (loadState === "loaded" || loadState === "loading") return;
    setLoadState("loading");
    try {
      const response = await places();
      setCatalog(response.data.places.filter(entry => (entry.suggestedStayMinutes ?? 0) > 0));
      setLoadState("loaded");
    } catch {
      setLoadState("failed");
    }
  }

  async function apply(operation: Operation) {
    if (await onEdit(operation)) setMode(null);
  }

  return <div className="activity-editor">
    <div className="activity-actions">
      <span>{status}</span>
      {editable && <>
        <button type="button" disabled={busy} aria-pressed={mode === "replace"} onClick={() => void showReplacements()}>替换地点</button>
        <button type="button" disabled={busy} aria-pressed={mode === "move"} onClick={() => setMode("move")}>移动活动</button>
      </>}
      {item.status !== "completed" && <button type="button" disabled={busy}
        onClick={() => void apply({ type: "set_status", itemId: item.id, status: item.status === "planned" ? "in_progress" : "completed" })}>
        {item.status === "planned" ? "开始活动" : "完成活动"}
      </button>}
    </div>
    {editable && mode === "replace" && <div className="activity-fields">
      {loadState === "failed" ? <button type="button" onClick={() => void showReplacements()}>地点加载失败，重试</button> : <>
        <label>新地点<select value={replacement} disabled={busy || loadState !== "loaded"} onChange={event => setReplacement(event.target.value)}>
          <option value="">{loadState === "loading" ? "加载地点中…" : "选择地点"}</option>
          {catalog.filter(entry => entry.id !== item.placeId).map(entry => <option key={entry.id} value={entry.id}>{entry.name}</option>)}
        </select></label>
        <button type="button" disabled={busy || !replacement} onClick={() => void apply({ type: "replace", itemId: item.id, placeId: replacement })}>确认替换</button>
      </>}
    </div>}
    {editable && mode === "move" && <div className="activity-fields">
      <label>目标日期<select value={targetDate} disabled={busy} onChange={event => { setTargetDate(event.target.value); setBefore(""); }}>
        {result.trip.days.map(day => <option key={day.date} value={day.date}>{day.date}</option>)}
      </select></label>
      <label>放置位置<select value={before} disabled={busy} onChange={event => setBefore(event.target.value)}>
        <option value="">当天最后</option>
        {targets.map(target => <option key={target.id} value={target.id}>{target.startsAt.slice(11, 16)} {place.get(target.placeId) ?? target.placeId}前</option>)}
      </select></label>
      <button type="button" disabled={busy} onClick={() => void apply({ type: "move", itemId: item.id, targetDate, beforeItemId: before || null })}>确认移动</button>
    </div>}
  </div>;
}
