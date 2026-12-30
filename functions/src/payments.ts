import * as crypto from "crypto";
import * as admin from "firebase-admin";
import { getFirestore } from "firebase-admin/firestore";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { onRequest } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";
import * as nodemailer from "nodemailer";

const gmailUser = defineSecret("GMAIL_USER");
const gmailAppPassword = defineSecret("GMAIL_APP_PASSWORD");
const paymentWebhookSecret = defineSecret("PAYMENT_WEBHOOK_SECRET");

const DEFAULT_DATABASE_ID =
  "ai-studio-android-flowstud-e0ac0ae0-1b41-409c-bb86-80dce4fb78cf";
const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID;
const REGION = "asia-southeast1";
const PROJECT_ID = process.env.GCLOUD_PROJECT || "gen-lang-client-0589240108";
const DEFAULT_ADMIN_EMAIL = "bca167430@gmail.com";
const LINK_TTL_MS = 7 * 24 * 60 * 60 * 1000; // 7 days

const ALLOWED_PLANS = new Set([
  "HARIAN",
  "MINGGUAN",
  "BULANAN PRO",
  "PREMIUM Veo",
]);

function getDb() {
  return getFirestore(admin.app(), DATABASE_ID);
}

function escapeHtml(raw: unknown): string {
  return String(raw ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function getUtcPeriodKeys(now = new Date()) {
  const year = now.getUTCFullYear();
  const month = String(now.getUTCMonth() + 1).padStart(2, "0");
  const day = String(now.getUTCDate()).padStart(2, "0");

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

function signAction(
  requestId: string,
  action: "approve" | "reject",
  expMs: number,
  secret: string
): string {
  return crypto
    .createHmac("sha256", secret)
    .update(`${requestId}.${action}.${expMs}`)
    .digest("hex");
}

function verifySignature(
  requestId: string,
  action: "approve" | "reject",
  expMs: number,
  providedSig: string,
  secret: string
): boolean {
  if (!secret || !providedSig || !Number.isFinite(expMs) || Date.now() > expMs) {
    return false;
  }
  const expected = signAction(requestId, action, expMs, secret);
  const a = Buffer.from(expected, "utf8");
  const b = Buffer.from(providedSig, "utf8");
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

function isValidId(id: unknown): id is string {
  return typeof id === "string" && /^[a-zA-Z0-9_-]{1,128}$/.test(id);
}

function formatRupiah(amount: unknown): string {
  const num = Number(amount || 0);
  return `Rp ${Math.round(num).toLocaleString("id-ID")}`;
}

async function createMailer() {
  const user = gmailUser.value().trim();
  const pass = gmailAppPassword.value().trim();
  if (!user || !pass) {
    return null;
  }
  return {
    user,
    transporter: nodemailer.createTransport({
      service: "gmail",
      auth: { user, pass },
    }),
  };
}

function buildResultPage(title: string, message: string, ok: boolean): string {
  const accent = ok ? "#0D9488" : "#DC2626";
  return `<!doctype html>
<html lang="id">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>${escapeHtml(title)} — Flow Studio</title>
</head>
<body style="font-family:system-ui,-apple-system,sans-serif;background:#0f172a;color:#f8fafc;margin:0;padding:32px;">
  <div style="max-width:460px;margin:40px auto;background:#1e293b;border:1px solid ${accent};border-radius:16px;padding:24px;">
    <h2 style="margin:0 0 12px;color:${accent};">${escapeHtml(title)}</h2>
    <p style="margin:0;line-height:1.6;color:#e2e8f0;">${escapeHtml(message)}</p>
  </div>
</body>
</html>`;
}

/**
 * Triggered automatically when a user submits a payment confirmation in Flow Studio.
 * Sends a Gmail alert to the Admin with HMAC-signed one-click Approve / Reject links.
 */
export const onPaymentRequestCreated = onDocumentCreated(
  {
    document: "payment_requests/{requestId}",
    database: DATABASE_ID,
    region: REGION,
    secrets: [gmailUser, gmailAppPassword, paymentWebhookSecret],
    timeoutSeconds: 60,
    memory: "256MiB",
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;

    const requestId = event.params.requestId;
    const data = snap.data() || {};
    if (data.status !== "PENDING") return;

    const mailer = await createMailer();
    if (!mailer) {
      console.warn("Gmail secrets (GMAIL_USER / GMAIL_APP_PASSWORD) not configured; skipping email alert.");
      return;
    }

    const adminEmail = (process.env.ADMIN_NOTIFY_EMAIL || DEFAULT_ADMIN_EMAIL).trim();
    const secret = paymentWebhookSecret.value().trim();
    const baseUrl = (
      process.env.PAYMENT_FUNCTION_BASE_URL ||
      `https://${REGION}-${PROJECT_ID}.cloudfunctions.net`
    ).replace(/\/+$/, "");

    const expMs = Date.now() + LINK_TTL_MS;
    const approveSig = secret ? signAction(requestId, "approve", expMs, secret) : "";
    const rejectSig = secret ? signAction(requestId, "reject", expMs, secret) : "";

    const approveUrl = secret
      ? `${baseUrl}/verifyPayment?requestId=${encodeURIComponent(requestId)}&action=approve&exp=${expMs}&sig=${approveSig}`
      : "";
    const rejectUrl = secret
      ? `${baseUrl}/verifyPayment?requestId=${encodeURIComponent(requestId)}&action=reject&exp=${expMs}&sig=${rejectSig}`
      : "";

    const safePlan = escapeHtml(data.requestedPlan);
    const safeName = escapeHtml(data.displayName || data.userEmail);
    const safeEmail = escapeHtml(data.userEmail);
    const safeUid = escapeHtml(data.userId);
    const safeSender = escapeHtml(data.senderInfo);
    const safeMethod = escapeHtml(data.paymentMethod || "DANA");
    const safeAmount = escapeHtml(formatRupiah(data.amountIdr));
    const safeRef = escapeHtml(data.referenceNote || "-");

    const actionButtonsHtml = secret
      ? `<div style="margin-top:20px;">
           <a href="${approveUrl}" style="display:inline-block;background:#0d9488;color:#ffffff;text-decoration:none;font-weight:600;padding:12px 18px;border-radius:10px;margin-right:10px;">Setujui &amp; Upgrade Otomatis</a>
           <a href="${rejectUrl}" style="display:inline-block;background:#dc2626;color:#ffffff;text-decoration:none;font-weight:600;padding:12px 18px;border-radius:10px;">Tolak</a>
         </div>
         <p style="font-size:12px;color:#64748b;margin-top:12px;">Tautan verifikasi ini berlaku 7 hari dan ditandatangani secara kriptografis.</p>`
      : `<p style="font-size:13px;color:#b45309;margin-top:16px;">Secret <code>PAYMENT_WEBHOOK_SECRET</code> belum diset — silakan setujui lewat Panel Admin di aplikasi.</p>`;

    const html = `
      <div style="font-family:system-ui,-apple-system,sans-serif;max-width:560px;margin:0 auto;padding:20px;border:1px solid #e2e8f0;border-radius:12px;">
        <h2 style="margin:0 0 12px;color:#0f172a;">Konfirmasi Pembayaran Baru — Flow Studio</h2>
        <p style="margin:0 0 14px;color:#334155;">Pengguna telah mengirim konfirmasi pembayaran dan menunggu verifikasi upgrade langganan.</p>
        <table style="width:100%;border-collapse:collapse;font-size:14px;">
          <tr><td style="padding:6px 0;color:#64748b;">ID Permintaan</td><td style="padding:6px 0;font-weight:600;">${escapeHtml(requestId)}</td></tr>
          <tr><td style="padding:6px 0;color:#64748b;">Pembeli</td><td style="padding:6px 0;">${safeName} (${safeEmail})</td></tr>
          <tr><td style="padding:6px 0;color:#64748b;">UID Akun</td><td style="padding:6px 0;font-family:monospace;font-size:12px;">${safeUid}</td></tr>
          <tr><td style="padding:6px 0;color:#64748b;">Paket Diminta</td><td style="padding:6px 0;font-weight:700;color:#4f46e5;">${safePlan}</td></tr>
          <tr><td style="padding:6px 0;color:#64748b;">Metode</td><td style="padding:6px 0;">${safeMethod}</td></tr>
          <tr><td style="padding:6px 0;color:#64748b;">Nama / No. Pengirim</td><td style="padding:6px 0;">${safeSender}</td></tr>
          <tr><td style="padding:6px 0;color:#64748b;">Nominal Transfer</td><td style="padding:6px 0;font-weight:700;">${safeAmount}</td></tr>
          <tr><td style="padding:6px 0;color:#64748b;">Referensi / Catatan</td><td style="padding:6px 0;">${safeRef}</td></tr>
        </table>
        ${actionButtonsHtml}
      </div>
    `;

    try {
      await mailer.transporter.sendMail({
        from: `"Flow Studio Billing" <${mailer.user}>`,
        to: adminEmail,
        subject: `[Flow Studio] Konfirmasi ${data.requestedPlan} — ${formatRupiah(data.amountIdr)} (${data.displayName || data.userEmail})`,
        html,
      });
    } catch (err) {
      console.error("Failed to send admin payment notification email", { requestId, err });
    }
  }
);

/**
 * Verifies a payment request via HMAC-signed Gmail link (GET) or Admin Firebase ID token (POST/GET).
 * Atomically upgrades user_profiles/{uid}.planStatus on approval and emails the buyer.
 */
export const verifyPayment = onRequest(
  {
    region: REGION,
    secrets: [gmailUser, gmailAppPassword, paymentWebhookSecret],
    timeoutSeconds: 60,
    memory: "256MiB",
  },
  async (req, res) => {
    const db = getDb();
    const requestId = req.method === "POST" ? req.body?.requestId : req.query.requestId;
    const rawAction = req.method === "POST" ? req.body?.action : req.query.action;
    const action = rawAction === "approve" || rawAction === "reject" ? rawAction : null;

    if (!isValidId(requestId) || !action) {
      res.status(400).send(buildResultPage("Parameter Tidak Valid", "ID permintaan atau aksi tidak valid.", false));
      return;
    }

    let verifierLabel = "";
    const authHeader = req.headers.authorization;
    const bearer = Array.isArray(authHeader) ? authHeader[0] : authHeader;
    if (bearer && bearer.startsWith("Bearer ")) {
      try {
        const decoded = await admin.auth().verifyIdToken(bearer.slice(7).trim(), true);
        const adminDoc = await db.collection("admins").doc(decoded.uid).get();
        const isBootstrap =
          decoded.email === DEFAULT_ADMIN_EMAIL && decoded.email_verified === true;
        if (!adminDoc.exists && !isBootstrap) {
          res.status(403).json({ error: "Akses admin diperlukan." });
          return;
        }
        verifierLabel = decoded.email || decoded.uid;
      } catch {
        res.status(401).json({ error: "Token login admin tidak valid." });
        return;
      }
    } else {
      const expMs = Number(req.query.exp || 0);
      const sig = typeof req.query.sig === "string" ? req.query.sig : "";
      const secret = paymentWebhookSecret.value().trim();
      if (!verifySignature(requestId, action, expMs, sig, secret)) {
        res
          .status(403)
          .send(buildResultPage("Tautan Tidak Valid / Kedaluwarsa", "Tanda tangan keamanan tidak cocok atau tautan sudah melewati 7 hari.", false));
        return;
      }
      verifierLabel = "gmail_verified_link";
      if (req.method === "GET" && req.query.confirm !== "1") {
        const expStr = String(req.query.exp || "");
        const sigStr = String(req.query.sig || "");
        const confirmUrl = `?requestId=${encodeURIComponent(requestId)}&action=${action}&exp=${encodeURIComponent(expStr)}&sig=${encodeURIComponent(sigStr)}&confirm=1`;
        const isApprove = action === "approve";
        const heading = isApprove ? "Konfirmasi Setujui & Upgrade" : "Konfirmasi Tolak Pembayaran";
        const btnColor = isApprove ? "#0D9488" : "#DC2626";
        const btnLabel = isApprove ? "Ya, Setujui & Upgrade Sekarang" : "Ya, Tolak Pembayaran";
        res.status(200).send(`<!doctype html>
<html lang="id">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>${escapeHtml(heading)} — Flow Studio</title>
</head>
<body style="font-family:system-ui,-apple-system,sans-serif;background:#0f172a;color:#f8fafc;margin:0;padding:32px;">
  <div style="max-width:460px;margin:40px auto;background:#1e293b;border:1px solid ${btnColor};border-radius:16px;padding:24px;">
    <h2 style="margin:0 0 12px;color:${btnColor};">${escapeHtml(heading)}</h2>
    <p style="margin:0 0 20px;line-height:1.6;color:#e2e8f0;">Pastikan dana sudah benar-benar masuk ke rekening DANA Anda sebelum menekan tombol di bawah.</p>
    <a href="${confirmUrl}" style="display:inline-block;background:${btnColor};color:#ffffff;text-decoration:none;font-weight:600;padding:12px 20px;border-radius:10px;">${escapeHtml(btnLabel)}</a>
  </div>
</body>
</html>`);
        return;
      }
    }

    const reqRef = db.collection("payment_requests").doc(requestId);
    let outcome: {
      status: "APPROVED" | "REJECTED";
      userEmail: string;
      displayName: string;
      requestedPlan: string;
      alreadyProcessed: boolean;
      currentStatus: string;
    };

    try {
      outcome = await db.runTransaction(async (tx) => {
        const reqSnap = await tx.get(reqRef);
        if (!reqSnap.exists) {
          throw new Error("NOT_FOUND");
        }
        const data = reqSnap.data() || {};
        const currentStatus = String(data.status || "PENDING");
        const requestedPlan = String(data.requestedPlan || "");
        const userId = String(data.userId || "");
        const userEmail = String(data.userEmail || "");
        const displayName = String(data.displayName || userEmail);

        if (currentStatus !== "PENDING") {
          return {
            status: currentStatus === "APPROVED" ? "APPROVED" : "REJECTED",
            userEmail,
            displayName,
            requestedPlan,
            alreadyProcessed: true,
            currentStatus,
          };
        }

        if (!ALLOWED_PLANS.has(requestedPlan) || !isValidId(userId)) {
          throw new Error("INVALID_REQUEST_DATA");
        }

        const nextStatus = action === "approve" ? "APPROVED" : "REJECTED";
        tx.update(reqRef, {
          status: nextStatus,
          verifiedBy: verifierLabel,
          verifiedNote:
            action === "approve"
              ? "Disetujui & paket otomatis diaktifkan."
              : "Pembayaran tidak dapat diverifikasi.",
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        });

        if (action === "approve") {
          const profileRef = db.collection("user_profiles").doc(userId);
          const keys = getUtcPeriodKeys();
          tx.update(profileRef, {
            planStatus: requestedPlan,
            videoHariIni: 0,
            videoMingguIni: 0,
            videoBulanIni: 0,
            lastDayKey: keys.dayKey,
            lastWeekKey: keys.weekKey,
            lastMonthKey: keys.monthKey,
          });
        }

        return {
          status: nextStatus,
          userEmail,
          displayName,
          requestedPlan,
          alreadyProcessed: false,
          currentStatus: nextStatus,
        };
      });
    } catch (err) {
      const code = err instanceof Error ? err.message : "";
      if (code === "NOT_FOUND") {
        res.status(404).send(buildResultPage("Tidak Ditemukan", "Data konfirmasi pembayaran tidak ditemukan.", false));
        return;
      }
      console.error("verifyPayment transaction failed", { requestId, action, err });
      res.status(500).send(buildResultPage("Gagal Memproses", "Terjadi kendala saat memperbarui langganan.", false));
      return;
    }

    // Notify buyer Gmail after first-time decision
    if (!outcome.alreadyProcessed && outcome.userEmail) {
      const mailer = await createMailer();
      if (mailer) {
        const approved = outcome.status === "APPROVED";
        const subject = approved
          ? `[Flow Studio] Paket ${outcome.requestedPlan} Sudah Aktif!`
          : `[Flow Studio] Konfirmasi Pembayaran Belum Dapat Diverifikasi`;
        const bodyHtml = approved
          ? `<div style="font-family:system-ui,-apple-system,sans-serif;max-width:520px;margin:0 auto;padding:20px;border:1px solid #0d9488;border-radius:12px;">
               <h2 style="color:#0d9488;margin:0 0 10px;">Upgrade Berhasil!</h2>
               <p>Halo ${escapeHtml(outcome.displayName)}, pembayaran Anda telah dikonfirmasi dan paket <strong>${escapeHtml(outcome.requestedPlan)}</strong> sudah aktif otomatis di aplikasi Flow Studio.</p>
               <p style="font-size:13px;color:#475569;">Silakan buka kembali aplikasi untuk langsung menikmati kuota baru Anda.</p>
             </div>`
          : `<div style="font-family:system-ui,-apple-system,sans-serif;max-width:520px;margin:0 auto;padding:20px;border:1px solid #dc2626;border-radius:12px;">
               <h2 style="color:#dc2626;margin:0 0 10px;">Konfirmasi Belum Disetujui</h2>
               <p>Halo ${escapeHtml(outcome.displayName)}, konfirmasi pembayaran untuk paket <strong>${escapeHtml(outcome.requestedPlan)}</strong> belum dapat diverifikasi.</p>
               <p style="font-size:13px;color:#475569;">Pastikan nominal dan nama pengirim sesuai, lalu kirim ulang konfirmasi dari aplikasi.</p>
             </div>`;
        try {
          await mailer.transporter.sendMail({
            from: `"Flow Studio Billing" <${mailer.user}>`,
            to: outcome.userEmail,
            subject,
            html: bodyHtml,
          });
        } catch (mailErr) {
          console.error("Failed to send buyer notification email", { requestId, mailErr });
        }
      }
    }

    if (req.method === "POST") {
      res.status(200).json({
        requestId,
        status: outcome.status,
        requestedPlan: outcome.requestedPlan,
        alreadyProcessed: outcome.alreadyProcessed,
      });
      return;
    }

    const title = outcome.alreadyProcessed
      ? "Sudah Diproses Sebelumnya"
      : outcome.status === "APPROVED"
        ? "Pembayaran Disetujui & Di-upgrade!"
        : "Konfirmasi Ditolak";
    const msg = outcome.alreadyProcessed
      ? `Permintaan ${requestId} sudah berstatus ${outcome.currentStatus}.`
      : outcome.status === "APPROVED"
        ? `Akun ${outcome.displayName} (${outcome.userEmail}) telah otomatis di-upgrade ke paket ${outcome.requestedPlan} dan notifikasi sudah dikirim ke Gmail pembeli.`
        : `Permintaan dari ${outcome.displayName} (${outcome.userEmail}) ditandai ditolak dan notifikasi sudah dikirim ke Gmail pembeli.`;

    res.status(200).send(buildResultPage(title, msg, outcome.status === "APPROVED"));
  }
);
