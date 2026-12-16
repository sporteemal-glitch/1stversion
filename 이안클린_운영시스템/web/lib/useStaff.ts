"use client";
import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { supabase } from "./supabase";

export interface Me { id: string; name: string; role: "admin" | "staff" | "client" }

/** 로그인한 직원 정보. 로그인 안 했거나 직원이 아니면 /login 으로 보낸다. */
export function useStaff() {
  const router = useRouter();
  const [me, setMe] = useState<Me | null>(null);

  useEffect(() => {
    let alive = true;
    (async () => {
      const { data: { session } } = await supabase.auth.getSession();
      if (!session) { router.replace("/login"); return; }
      const { data, error } = await supabase
        .from("profiles").select("id, name, role").eq("id", session.user.id).maybeSingle();
      if (!alive) return;
      if (error || !data || data.role !== "staff") {
        await supabase.auth.signOut();
        router.replace("/login?reason=role");
        return;
      }
      setMe(data as Me);
    })();
    return () => { alive = false; };
  }, [router]);

  return me;
}
