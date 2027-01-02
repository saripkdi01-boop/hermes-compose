/**
 * Code86 — kontrak React/TypeScript untuk panel Lab antrean prompt.
 *
 * Ini fondasi tipe yang selaras dengan PromptQueue.kt, BUKAN panel React
 * yang sudah hidup di APK. Hermes tetap native Kotlin/Compose; panel
 * React hanya boleh ditambah sebagai permukaan Lab/web terpisah dengan
 * bundle lazy-load dan tanpa menduplikasi state Kotlin.
 */
export type PromptJobKind =
  | "NORMAL"
  | "CONTEXT"
  | "CORRECTION"
  | "PRIORITY"
  | "STOP";

export type PromptJobStatus =
  | "QUEUED"
  | "RUNNING"
  | "STEERING"
  | "WAITING_APPROVAL"
  | "PAUSED"
  | "CANCELLED"
  | "FAILED"
  | "COMPLETED";

export interface PromptJob {
  id: string;
  convId: number;
  text: string;
  kind: PromptJobKind;
  priority: number;
  seq: number;
  status: PromptJobStatus;
  createdAt: number;
  attempts: number;
  checkpoint: string;
  idempotencyKey: string;
}

export interface PromptQueueSnapshot {
  version: 1;
  jobs: PromptJob[];
}

export type PromptQueueAction =
  | { type: "cancel"; jobId: string }
  | { type: "prioritize"; jobId: string }
  | { type: "checkpoint"; jobId: string }
  | { type: "move"; jobId: string; delta: -1 | 1 }
  | { type: "resume"; jobId: string };
