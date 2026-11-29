import { ArrowUpRight, Compass, MapPin } from "lucide-react";
import { useState } from "react";
import type { Point, TripResult } from "./api";

export type NumberedStop = { item: TripResult["trip"]["days"][number]["items"][number]; number: number };

export function TripMap({ stops, result, selected, onSelect, enableAmap = false }: {
  stops: NumberedStop[]; result: TripResult; selected: string; onSelect: (id: string) => void; enableAmap?: boolean;
}) {
  const [view, setView] = useState<"map" | "route">("map");
  const groups = new Map<string, NumberedStop[]>();
  for (const stop of stops) {
    const group = groups.get(stop.item.placeId);
    if (group) group.push(stop);
    else groups.set(stop.item.placeId, [stop]);
  }
  const points = Array.from(groups).flatMap(([placeId, visits]) => {
    const place = result.places.find(place => place.id === placeId);
    return place ? [{ ...place, visits }] : [];
  });
  const activePlace = points.find(place => place.visits.some(visit => visit.item.id === selected)) ?? points[0];
  const showControls = enableAmap && !!activePlace;
  const mapVisible = showControls && view === "map";
  const hasAmapRoute = stops.some(({ item }) => item.incomingLeg?.source === "高德路线" && item.incomingLeg.path.length > 1);
  const paths = stops.flatMap(({ item }) => item.incomingLeg?.path ?? []);
  const all = [...points.map(place => place.location), ...paths];
  const west = Math.min(...all.map(point => point.lng));
  const east = Math.max(...all.map(point => point.lng));
  const south = Math.min(...all.map(point => point.lat));
  const north = Math.max(...all.map(point => point.lat));
  const lonSpan = Math.max(east - west, 0.013);
  const latSpan = Math.max(north - south, 0.013);
  const project = (point: Point) => ({
    x: 50 + (point.lng - (west + east) / 2) / lonSpan * 67,
    y: 52 - (point.lat - (south + north) / 2) / latSpan * 54,
  });
  const originPath = stops[0]?.number === 1 && stops[0].item.startsAt.startsWith(result.trip.startDate)
    ? stops[0].item.incomingLeg?.path[0] : undefined;
  const origin = originPath && project(originPath);

  const embedParams = activePlace && new URLSearchParams({
    lng: String(activePlace.location.lng), lat: String(activePlace.location.lat),
    name: activePlace.name, platform: "pc", src: "GuilinGo",
  });
  const markerParams = activePlace && new URLSearchParams({
    position: `${activePlace.location.lng},${activePlace.location.lat}`, name: activePlace.name,
    coordinate: "gaode", src: "GuilinGo",
  });
  return <section id="trip-map" className="map-panel" aria-label="行程地图">
    <div className="map-top">
      {showControls ? <div className="map-modes" role="group" aria-label="地图视图">
        <button type="button" aria-pressed={mapVisible} onClick={() => setView("map")}>高德地图</button>
        <button type="button" aria-pressed={!mapVisible} onClick={() => setView("route")}>行程路线</button>
      </div> : <span><Compass size={16} /> 路线示意</span>}
      {showControls && markerParams ? <a className="map-open-link" href={`https://uri.amap.com/marker?${markerParams}`}
        target="_blank" rel="noopener noreferrer">在高德打开 <ArrowUpRight size={14} /></a> : <span>桂林 · 阳朔</span>}
    </div>
    {mapVisible && embedParams ? <iframe className="map-embed" src={`https://www.amap.com/ssr/embed/place?${embedParams}`}
      title={`${activePlace.name}的高德地图`} referrerPolicy="strict-origin-when-cross-origin" allowFullScreen />
      : !stops.length ? <p className="map-empty">当天没有可定位的行程。</p> : <>
      <svg className="map-lines" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
        {stops.map(({ item }) => item.incomingLeg?.status === "available" && item.incomingLeg.path.length > 0 &&
          <polyline key={item.id} points={item.incomingLeg.path.map(point => { const p = project(point); return `${p.x},${p.y}`; }).join(" ")} />)}
      </svg>
      {origin && <span className="map-origin" style={{ left: `${origin.x}%`, top: `${origin.y}%` }}>
        <MapPin size={15} />{result.trip.origin.name}
      </span>}
      {points.map(place => {
        const point = project(place.location);
        return <div key={place.id} className="map-stop" style={{ left: `${point.x}%`, top: `${point.y}%` }}>
          <div className="map-visits">{place.visits.map(({ item, number }) => <button key={item.id} type="button"
            aria-label={`${number} ${place.name}`} aria-pressed={selected === item.id} onClick={() => onSelect(item.id)}>{number}</button>)}</div>
          <strong>{place.name}</strong>
        </div>;
      })}
    </>}
    {!mapVisible && <div className="map-bottom"><MapPin size={14} />
      {hasAmapRoute ? "路线来自高德 · 示意底图" : "路线示意"}
    </div>}
  </section>;
}
