import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "桂途 GuilinGo",
  description: "规划桂林山水与文化之旅，随天气和节奏调整行程。",
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return <html lang="zh-CN"><body>{children}</body></html>;
}
