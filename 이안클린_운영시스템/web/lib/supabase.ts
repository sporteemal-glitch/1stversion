import { createClient } from "@supabase/supabase-js";

// 브라우저에서 쓰는 클라이언트. 권한은 DB의 RLS가 판단하므로 anon 키만 사용한다.
export const supabase = createClient(
  process.env.NEXT_PUBLIC_SUPABASE_URL!,
  process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,
);

export const PHOTO_BUCKET = "job-photos";

// Postgres/PostgREST 오류 메시지에서 사용자에게 보여줄 문장만 꺼낸다
export function errText(e: unknown): string {
  if (e && typeof e === "object" && "message" in e) return String((e as { message: unknown }).message);
  return "알 수 없는 오류가 발생했습니다";
}
