const TZ = "Asia/Seoul";

/** 서울 기준 오늘 날짜 (YYYY-MM-DD) */
export function seoulToday(d = new Date()): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: TZ, year: "numeric", month: "2-digit", day: "2-digit" }).format(d);
}

/** 시각 HH:MM (서울) */
export function hm(iso: string | null | undefined): string {
  if (!iso) return "-";
  return new Intl.DateTimeFormat("ko-KR", { timeZone: TZ, hour: "2-digit", minute: "2-digit", hour12: false }).format(new Date(iso));
}

/** 12월 16일 (수) */
export function dateKo(ymd: string): string {
  const d = new Date(ymd + "T12:00:00+09:00");
  return new Intl.DateTimeFormat("ko-KR", { timeZone: TZ, month: "long", day: "numeric", weekday: "short" })
    .format(d).replace(/\((.)\)/, "($1)");
}
