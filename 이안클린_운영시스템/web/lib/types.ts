export type JobStatus = "scheduled" | "in_progress" | "submitted" | "cancelled";
export type Judgement = "ok" | "warning" | "critical";
export type Phase = "before" | "after";

/** v_job_board 뷰 한 행 */
export interface JobRow {
  id: string;
  work_date: string;
  status: JobStatus;
  judgement: Judgement | null;
  scheduled_start: string;
  scheduled_end: string;
  checked_in_at: string | null;
  submitted_at: string | null;
  late_minutes: number | null;
  site_id: string;
  site_name: string;
  client_name: string;
  service_type: string;
  staff_name: string | null;
  checks_done: number;
  checks_total: number;
  photos_before: number;
  photos_after: number;
  min_before_photos: number;
  min_after_photos: number;
}

export interface CheckRow {
  checklist_item_id: string;
  label: string;
  required: boolean;
  checked: boolean;
  sort_order: number;
}

export interface PhotoRow {
  id: string;
  phase: Phase;
  storage_path: string;
  created_at: string;
}

export const STATUS_LABEL: Record<JobStatus, string> = {
  scheduled: "예정", in_progress: "진행 중", submitted: "보고 완료", cancelled: "취소",
};
