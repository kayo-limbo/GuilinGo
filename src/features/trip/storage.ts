import type { Trip, TripResult } from "./api";

export type Workspace = {
  schemaVersion: 1;
  prompt: string;
  preferences: Trip["preferences"] | null;
  result: TripResult | null;
  demo: boolean;
};

export class StaleWorkspace extends Error {}

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open("guilingo", 2);
    request.onupgradeneeded = () => {
      if (!request.result.objectStoreNames.contains("workspace")) {
        request.result.createObjectStore("workspace");
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
    request.onblocked = () => reject(new Error("浏览器存储暂不可用。"));
  });
}

function valid(record: unknown): record is Workspace {
  if (!record || typeof record !== "object") return false;
  const value = record as Partial<Workspace>;
  const result = value.result;
  return value.schemaVersion === 1 && typeof value.prompt === "string" &&
    (result === null || (typeof result?.trip?.id === "string" &&
      Number.isInteger(result.trip.version) && !!result.trip.budget &&
      Array.isArray(result.trip.days) && result.trip.days.every(day => Array.isArray(day.items)) &&
      Array.isArray(result.issues) && Array.isArray(result.places) &&
      Array.isArray(result.weather) && Array.isArray(result.toolRuns)));
}

export async function loadWorkspace() {
  const db = await open();
  return new Promise<Workspace | null>((resolve, reject) => {
    const tx = db.transaction("workspace");
    const record = tx.objectStore("workspace").get("current");
    tx.oncomplete = () => {
      db.close();
      if (record.result === undefined) resolve(null);
      else if (valid(record.result)) resolve(record.result);
      else reject(new Error("无法读取这条行程记录。"));
    };
    tx.onabort = () => { db.close(); reject(tx.error); };
  });
}

export async function storeWorkspace(next: Workspace | null, previous?: Pick<Trip, "id" | "version">) {
  const db = await open();
  return new Promise<void>((resolve, reject) => {
    const tx = db.transaction("workspace", "readwrite");
    const store = tx.objectStore("workspace");
    const record = store.get("current");
    let stale = false;
    record.onsuccess = () => {
      const current = record.result?.result?.trip;
      if (next && (current?.id !== previous?.id || current?.version !== previous?.version)) {
        stale = true;
        tx.abort();
      } else if (next) store.put(next, "current");
      else store.delete("current");
    };
    tx.oncomplete = () => { db.close(); resolve(); };
    tx.onabort = () => { db.close(); reject(stale ? new StaleWorkspace() : tx.error); };
  });
}
