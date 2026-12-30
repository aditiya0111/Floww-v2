import * as crypto from "crypto";
import * as fs from "fs";
import * as admin from "firebase-admin";
import { getFirestore } from "firebase-admin/firestore";
import { onRequest } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";
import { GoogleGenAI } from "@google/genai";

admin.initializeApp();

export { onPaymentRequestCreated, verifyPayment } from "./payments";

const geminiApiKey = defineSecret("GEMINI_API_KEY");

const DEFAULT_DATABASE_ID =
  "ai-studio-android-flowstud-e0ac0ae0-1b41-409c-bb86-80dce4fb78cf";
const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID;
const db = getFirestore(admin.app(), DATABASE_ID);

const ALLOWED_MODELS = new Set([
  "veo-3.1-fast-generate-preview",
  "veo-3.1-generate-preview",
]);
const ALLOWED_RATIOS = new Set(["16:9", "9:16"]);
const ALLOWED_DURATIONS = new Set([4, 6, 8]);
const ALLOWED_MIME_TYPES = new Set(["image/jpeg", "image/png"]);
const MAX_IMAGE_BASE64_BYTES = 8 * 1024 * 1024; // ~6MB raw image
const MAX_PROMPT_LENGTH = 900;

interface PlanQuotaLimit {
  daily: number;
  weekly?: number;
  monthly?: number;
}

const PAID_VEO_PLAN_LIMITS: Record<string, PlanQuotaLimit> = {
  "HARIAN": { daily: 3 },
  "MINGGUAN": { daily: 3, weekly: 15 },
  "BULANAN PRO": { daily: 3, monthly: 60 },
  "PREMIUM Veo": { daily: 1, monthly: 20 },
};

const GLOBAL_DAILY_LIMIT = Math.max(
  1,
  Number.parseInt(process.env.MAX_GLOBAL_DAILY_VEO_JOBS || "10", 10) || 10
);
const ACTIVE_JOB_LOCK_MS = 5 * 60 * 1000; // 5 minutes

function isRateLimitError(err: unknown): boolean {
  const msg = err instanceof Error ? err.message.toLowerCase() : String(err).toLowerCase();
  return msg.includes("429") || msg.includes("resource_exhausted") || msg.includes("rate limit") || msg.includes("quota");
}

interface AuthContext {
  uid: string;
  email: string;
  isAdmin: boolean;
}

interface QuotaPeriodKeys {
  dayKey: string;
  weekKey: string;
  monthKey: string;
}

function getUtcPeriodKeys(now = new Date()): QuotaPeriodKeys {
  const year = now.getUTCFullYear();
  const month = String(now.getUTCMonth() + 1).padStart(2, "0");
  const day = String(now.getUTCDate()).padStart(2, "0");

  // ISO week calculation in UTC
  const tmp = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate()));
  const dayNum = tmp.getUTCDay() || 7;
  tmp.setUTCDate(tmp.getUTCDate() + 4 - dayNum);
  const yearStart = new Date(Date.UTC(tmp.getUTCFullYear(), 0, 1));
  const weekNo = Math.ceil(((tmp.getTime() - yearStart.getTime()) / 86400000 + 1) / 7);

  return {
    dayKey: `${year}-${month}-${day}`,
    weekKey: `${tmp.getUTCFullYear()}-W${String(weekNo).padStart(2, "0")}`,
    monthKey: `${year}-${month}`,
  };
}

async function verifyCaller(req: {
  headers: Record<string, string | string[] | undefined>;
}): Promise<AuthContext | null> {
  const header = req.headers.authorization;
  const authHeader = Array.isArray(header) ? header[0] : header;
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    return null;
  }
  const idToken = authHeader.slice("Bearer ".length).trim();
  if (!idToken) return null;

  try {
    const decoded = await admin.auth().verifyIdToken(idToken, true);
    const adminDoc = await db.collection("admins").doc(decoded.uid).get();
    return {
      uid: decoded.uid,
      email: decoded.email || "",
      isAdmin: adminDoc.exists,
    };
  } catch {
    return null;
  }
}

function resolveModel(requested: unknown): string {
  const configured = process.env.VEO_MODEL || "veo-3.1-fast-generate-preview";
  if (typeof requested === "string" && ALLOWED_MODELS.has(requested)) {
    return requested;
  }
  return ALLOWED_MODELS.has(configured) ? configured : "veo-3.1-fast-generate-preview";
}

function isValidJobId(id: unknown): id is string {
  return typeof id === "string" && /^[a-f0-9-]{16,64}$/i.test(id);
}

async function releaseUserJobLock(uid: string, jobId: string): Promise<void> {
  if (!uid) return;
  const lockRef = db.collection("veo_user_locks").doc(uid);
  try {
    await db.runTransaction(async (tx) => {
      const snap = await tx.get(lockRef);
      if (snap.data()?.jobId === jobId) {
        tx.set(lockRef, {
          jobId,
          status: "IDLE",
          startedAtMs: 0,
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      }
    });
  } catch (lockErr) {
    console.error("Failed to release Veo lock", { jobId, uid, lockErr });
  }
}

/**
 * Starts an asynchronous Veo video generation job.
 * Requires a valid Firebase Auth ID token AND either Admin access or an active paid Veo plan quota.
 */
export const generateVeoVideo = onRequest(
  {
    region: "asia-southeast1",
    secrets: [geminiApiKey],
    timeoutSeconds: 60,
    memory: "512MiB",
    maxInstances: 10,
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "Method not allowed. Use POST." });
      return;
    }

    const caller = await verifyCaller(req);
    if (!caller) {
      res.status(401).json({ error: "Login Google diperlukan untuk memakai Veo." });
      return;
    }

    const body = (req.body && typeof req.body === "object") ? req.body as Record<string, unknown> : {};
    const prompt = typeof body.prompt === "string" ? body.prompt.trim() : "";
    if (!prompt || prompt.length > MAX_PROMPT_LENGTH) {
      res.status(400).json({ error: `Prompt wajib diisi (maks ${MAX_PROMPT_LENGTH} karakter).` });
      return;
    }

    const aspectRatio = typeof body.aspectRatio === "string" && ALLOWED_RATIOS.has(body.aspectRatio)
      ? body.aspectRatio
      : "9:16";
    const durationNum = typeof body.durationSeconds === "number" ? Math.round(body.durationSeconds) : 6;
    const durationSeconds = ALLOWED_DURATIONS.has(durationNum) ? durationNum : 6;
    const model = resolveModel(body.model);

    const imageBase64 = typeof body.imageBase64 === "string" ? body.imageBase64.trim() : "";
    const imageMimeType = typeof body.imageMimeType === "string" ? body.imageMimeType.trim() : "image/jpeg";
    if (imageBase64) {
      if (imageBase64.length > MAX_IMAGE_BASE64_BYTES) {
        res.status(413).json({ error: "Ukuran foto referensi terlalu besar (maks 6 MB)." });
        return;
      }
      if (!ALLOWED_MIME_TYPES.has(imageMimeType)) {
        res.status(400).json({ error: "Format foto hanya mendukung JPG atau PNG." });
        return;
      }
      if (!/^[A-Za-z0-9+/=\r\n]+$/.test(imageBase64)) {
        res.status(400).json({ error: "Data foto base64 tidak valid." });
        return;
      }
    }

    // Server-side plan, global daily safety cap, active-job lock & quota check inside a transaction
    const profileRef = db.collection("user_profiles").doc(caller.uid);
    const lockRef = db.collection("veo_user_locks").doc(caller.uid);
    const jobId = crypto.randomUUID();
    const jobRef = db.collection("veo_jobs").doc(jobId);

    let quotaConsumed = false;
    let globalConsumed = false;
    let lockAcquired = false;
    let checkedPlanLabel = "";
    let checkedPlanLimit: PlanQuotaLimit | null = null;
    const keys = getUtcPeriodKeys();
    const usageRef = db.collection("veo_usage").doc(keys.dayKey);
    const nowMs = Date.now();

    try {
      await db.runTransaction(async (tx) => {
        const [profileSnap, usageSnap, lockSnap] = await Promise.all([
          tx.get(profileRef),
          tx.get(usageRef),
          tx.get(lockRef),
        ]);

        const lockData = lockSnap.data() || {};
        const lockedAtMs = Number(lockData.startedAtMs || 0);
        if (lockData.status === "PROCESSING" && nowMs - lockedAtMs < ACTIVE_JOB_LOCK_MS) {
          throw new Error("JOB_ALREADY_RUNNING");
        }

        const globalCount = Number(usageSnap.data()?.count || 0);
        if (!caller.isAdmin && globalCount >= GLOBAL_DAILY_LIMIT) {
          throw new Error("GLOBAL_DAILY_LIMIT");
        }

        if (!caller.isAdmin) {
          const data = profileSnap.data() || {};
          const planStatus = typeof data.planStatus === "string" ? data.planStatus : "GRATIS";
          const limit = PAID_VEO_PLAN_LIMITS[planStatus];
          if (!limit) {
            throw new Error("PLAN_REQUIRED");
          }
          checkedPlanLabel = planStatus;
          checkedPlanLimit = limit;

          const lastDayKey = typeof data.lastDayKey === "string" ? data.lastDayKey : "";
          const lastWeekKey = typeof data.lastWeekKey === "string" ? data.lastWeekKey : "";
          const lastMonthKey = typeof data.lastMonthKey === "string" ? data.lastMonthKey : "";
          const dayCount = lastDayKey === keys.dayKey ? Number(data.videoHariIni || 0) : 0;
          const weekCount = lastWeekKey === keys.weekKey ? Number(data.videoMingguIni || 0) : 0;
          const monthCount = lastMonthKey === keys.monthKey ? Number(data.videoBulanIni || 0) : 0;

          if (limit.monthly !== undefined && monthCount >= limit.monthly) {
            throw new Error("MONTHLY_QUOTA_EXCEEDED");
          }
          if (limit.weekly !== undefined && weekCount >= limit.weekly) {
            throw new Error("WEEKLY_QUOTA_EXCEEDED");
          }
          if (dayCount >= limit.daily) {
            throw new Error("DAILY_QUOTA_EXCEEDED");
          }

          tx.update(profileRef, {
            videoHariIni: dayCount + 1,
            videoMingguIni: weekCount + 1,
            videoBulanIni: monthCount + 1,
            lastDayKey: keys.dayKey,
            lastWeekKey: keys.weekKey,
            lastMonthKey: keys.monthKey,
          });
        }

        tx.set(
          usageRef,
          {
            dayKey: keys.dayKey,
            count: globalCount + 1,
            updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          },
          { merge: true }
        );

        tx.set(lockRef, {
          jobId,
          status: "PROCESSING",
          startedAtMs: nowMs,
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      });
      quotaConsumed = !caller.isAdmin;
      globalConsumed = true;
      lockAcquired = true;
    } catch (err) {
      const code = err instanceof Error ? err.message : "";
      if (code === "JOB_ALREADY_RUNNING") {
        res.status(429).json({
          error: "Masih ada video Veo yang sedang diproses untuk akun ini. Tunggu hingga selesai.",
        });
        return;
      }
      if (code === "GLOBAL_DAILY_LIMIT") {
        res.status(429).json({
          error: `Batas aman harian server Veo tercapai (${GLOBAL_DAILY_LIMIT}/${GLOBAL_DAILY_LIMIT}). Coba lagi besok.`,
        });
        return;
      }
      if (code === "PLAN_REQUIRED") {
        res.status(403).json({
          error: "Render video AI Veo khusus paket berbayar (HARIAN, MINGGUAN, BULANAN PRO, PREMIUM Veo) atau Admin.",
        });
        return;
      }
      if (code === "MONTHLY_QUOTA_EXCEEDED") {
        const cap = checkedPlanLimit?.monthly ?? 0;
        res.status(429).json({
          error: `Kuota bulanan ${checkedPlanLabel} sudah habis (${cap}/${cap}).`,
        });
        return;
      }
      if (code === "WEEKLY_QUOTA_EXCEEDED") {
        const cap = checkedPlanLimit?.weekly ?? 0;
        res.status(429).json({
          error: `Kuota mingguan ${checkedPlanLabel} sudah habis (${cap}/${cap}).`,
        });
        return;
      }
      if (code === "DAILY_QUOTA_EXCEEDED") {
        const cap = checkedPlanLimit?.daily ?? 0;
        res.status(429).json({
          error: `Kuota harian ${checkedPlanLabel} sudah habis (${cap}/${cap}). Coba lagi besok.`,
        });
        return;
      }
      res.status(500).json({ error: "Gagal memverifikasi kuota akun." });
      return;
    }

    const releaseLockIfOwned = async () => {
      if (!lockAcquired) return;
      lockAcquired = false;
      await releaseUserJobLock(caller.uid, jobId);
    };

    const refundQuotaIfNeeded = async () => {
      await releaseLockIfOwned();
      if (!quotaConsumed && !globalConsumed) return;
      const shouldRefundUser = quotaConsumed;
      const shouldRefundGlobal = globalConsumed;
      quotaConsumed = false;
      globalConsumed = false;
      try {
        await db.runTransaction(async (tx) => {
          const [profileSnap, usageSnap] = await Promise.all([
            shouldRefundUser ? tx.get(profileRef) : Promise.resolve(null),
            shouldRefundGlobal ? tx.get(usageRef) : Promise.resolve(null),
          ]);
          if (profileSnap) {
            const data = profileSnap.data() || {};
            const updates: Record<string, number> = {};
            if (data.lastDayKey === keys.dayKey && Number(data.videoHariIni || 0) > 0) {
              updates.videoHariIni = Number(data.videoHariIni) - 1;
            }
            if (data.lastWeekKey === keys.weekKey && Number(data.videoMingguIni || 0) > 0) {
              updates.videoMingguIni = Number(data.videoMingguIni) - 1;
            }
            if (data.lastMonthKey === keys.monthKey && Number(data.videoBulanIni || 0) > 0) {
              updates.videoBulanIni = Number(data.videoBulanIni) - 1;
            }
            if (Object.keys(updates).length > 0) {
              tx.update(profileRef, updates);
            }
          }
          if (usageSnap) {
            const currentGlobal = Number(usageSnap.data()?.count || 0);
            if (currentGlobal > 0) {
              tx.set(usageRef, { count: currentGlobal - 1 }, { merge: true });
            }
          }
        });
      } catch (refundErr) {
        console.error("Failed to refund Veo quota", { jobId, uid: caller.uid, refundErr });
      }
    };

    const apiKey = geminiApiKey.value();
    if (!apiKey) {
      await refundQuotaIfNeeded();
      res.status(500).json({ error: "Secret GEMINI_API_KEY belum diatur di Cloud Functions." });
      return;
    }

    try {
      const ai = new GoogleGenAI({ apiKey });
      const requestPayload: Parameters<typeof ai.models.generateVideos>[0] = {
        model,
        prompt,
        config: {
          aspectRatio,
          durationSeconds,
          personGeneration: "allow_adult",
        },
      };

      if (imageBase64) {
        requestPayload.image = {
          imageBytes: imageBase64.replace(/\s+/g, ""),
          mimeType: imageMimeType,
        };
      }

      const operation = await ai.models.generateVideos(requestPayload);
      const operationName = operation.name || "";
      if (!operationName) {
        throw new Error("Operasi Veo tidak mengembalikan operationName.");
      }

      await jobRef.set({
        jobId,
        userId: caller.uid,
        model,
        aspectRatio,
        durationSeconds,
        status: "PROCESSING",
        operationName,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });

      res.status(202).json({
        jobId,
        status: "PROCESSING",
        model,
      });
    } catch (err) {
      await refundQuotaIfNeeded();
      const message = err instanceof Error ? err.message : "Gagal memulai render Veo.";
      console.error("generateVeoVideo failed", { jobId, uid: caller.uid, message });
      await jobRef.set({
        jobId,
        userId: caller.uid,
        model,
        status: "FAILED",
        error: message.slice(0, 400),
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });
      if (isRateLimitError(err)) {
        res.status(429).json({
          error: "Antrean API Veo sedang penuh (rate limit). Kuota Anda sudah dikembalikan, coba lagi beberapa menit.",
        });
        return;
      }
      res.status(502).json({ error: message.slice(0, 300) });
    }
  }
);

/**
 * Polls a Veo video job by jobId. Enforces strict owner/admin access.
 * Once completed, uploads the MP4 into Cloud Storage and returns a signed download URL.
 */
export const veoJobStatus = onRequest(
  {
    region: "asia-southeast1",
    secrets: [geminiApiKey],
    timeoutSeconds: 60,
    memory: "512MiB",
    maxInstances: 10,
  },
  async (req, res) => {
    if (req.method !== "GET") {
      res.status(405).json({ error: "Method not allowed. Use GET." });
      return;
    }

    const caller = await verifyCaller(req);
    if (!caller) {
      res.status(401).json({ error: "Login Google diperlukan." });
      return;
    }

    const jobId = req.query.jobId;
    if (!isValidJobId(jobId)) {
      res.status(400).json({ error: "Parameter jobId tidak valid." });
      return;
    }

    const jobRef = db.collection("veo_jobs").doc(jobId);
    const snap = await jobRef.get();
    if (!snap.exists) {
      res.status(404).json({ error: "Job render Veo tidak ditemukan." });
      return;
    }

    const job = snap.data() || {};
    if (job.userId !== caller.uid && !caller.isAdmin) {
      res.status(403).json({ error: "Anda tidak memiliki akses ke job ini." });
      return;
    }

    if (job.status === "DONE" && typeof job.videoUrl === "string") {
      res.status(200).json({
        jobId,
        status: "DONE",
        videoUrl: job.videoUrl,
        model: job.model || "",
      });
      return;
    }

    if (job.status === "FAILED") {
      res.status(200).json({
        jobId,
        status: "FAILED",
        error: typeof job.error === "string" ? job.error : "Render Veo gagal.",
      });
      return;
    }

    const operationName = typeof job.operationName === "string" ? job.operationName : "";
    if (!operationName) {
      res.status(500).json({ error: "Metadata operasi Veo tidak lengkap." });
      return;
    }

    const apiKey = geminiApiKey.value();
    if (!apiKey) {
      res.status(500).json({ error: "Secret GEMINI_API_KEY belum diatur di Cloud Functions." });
      return;
    }

    try {
      const ai = new GoogleGenAI({ apiKey });
      // Poll the long-running operation using its operation name
      const op = await ai.operations.getVideosOperation({
        operation: { name: operationName } as Parameters<typeof ai.operations.getVideosOperation>[0]["operation"],
      });

      if (!op.done) {
        res.status(200).json({
          jobId,
          status: "PROCESSING",
          model: job.model || "",
        });
        return;
      }

      if (op.error) {
        const errMsg = typeof op.error.message === "string" ? op.error.message : "Veo mengembalikan error.";
        await jobRef.update({
          status: "FAILED",
          error: errMsg.slice(0, 400),
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        });
        await releaseUserJobLock(String(job.userId || caller.uid), jobId);
        res.status(200).json({ jobId, status: "FAILED", error: errMsg.slice(0, 300) });
        return;
      }

      const generated = op.response?.generatedVideos?.[0]?.video;
      if (!generated) {
        throw new Error("Veo selesai tanpa mengembalikan file video.");
      }

      // Download bytes server-side so the API key never leaves Cloud Functions
      const tmpPath = `/tmp/veo_${jobId}.mp4`;
      let signedUrl = "";
      const destPath = `veo_videos/${job.userId}/${jobId}.mp4`;
      try {
        await ai.files.download({
          file: generated,
          downloadPath: tmpPath,
        });

        const bucket = admin.storage().bucket();
        await bucket.upload(tmpPath, {
          destination: destPath,
          metadata: {
            contentType: "video/mp4",
            cacheControl: "private, max-age=3600",
          },
        });

        const [url] = await bucket.file(destPath).getSignedUrl({
          action: "read",
          expires: Date.now() + 24 * 60 * 60 * 1000, // 24 hours
        });
        signedUrl = url;
      } finally {
        if (fs.existsSync(tmpPath)) {
          fs.unlinkSync(tmpPath);
        }
      }

      await jobRef.update({
        status: "DONE",
        storagePath: destPath,
        videoUrl: signedUrl,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });
      await releaseUserJobLock(String(job.userId || caller.uid), jobId);

      res.status(200).json({
        jobId,
        status: "DONE",
        videoUrl: signedUrl,
        model: job.model || "",
      });
    } catch (err) {
      if (isRateLimitError(err)) {
        res.status(200).json({
          jobId,
          status: "PROCESSING",
          model: job.model || "",
        });
        return;
      }
      const message = err instanceof Error ? err.message : "Gagal memeriksa status Veo.";
      console.error("veoJobStatus failed", { jobId, uid: caller.uid, message });
      res.status(502).json({ error: message.slice(0, 300) });
    }
  }
);
