import type { MetadataRoute } from "next";

// 홈 화면에 추가하면 앱처럼 전체 화면으로 열린다
export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "이안클린 현장 보고",
    short_name: "이안클린",
    start_url: "/staff",
    display: "standalone",
    background_color: "#F3F5F6",
    theme_color: "#0F766E",
    lang: "ko",
    icons: [{ src: "/icon.svg", sizes: "any", type: "image/svg+xml" }],
  };
}
