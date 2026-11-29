import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  agentRules: false,
  devIndicators: false,
  ...(process.env.GUILINGO_STANDALONE === "1" ? { output: "standalone" } : {}),
  allowedDevOrigins: ["127.0.0.1"],
  async rewrites() {
    const backend = process.env.GUILINGO_API_ORIGIN?.trim();
    if (process.env.NEXT_PUBLIC_GUILINGO_API_MODE !== "live" || !backend) return [];
    const { origin } = new URL(backend);
    return [{ source: "/api/v1/:path*", destination: `${origin}/api/v1/:path*` }];
  },
};

export default nextConfig;
