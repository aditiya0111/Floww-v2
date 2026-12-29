(() => {
  const STORAGE_KEY = "flow_studio_github_repo";
  const REPO_PATTERN = /^[a-zA-Z0-9_.-]+\/[a-zA-Z0-9_.-]+$/;

  const el = {
    syncDot: document.getElementById("sync-dot"),
    syncText: document.getElementById("sync-status-text"),
    downloadBtn: document.getElementById("download-apk-btn"),
    downloadLabel: document.getElementById("download-btn-label"),
    githubBtn: document.getElementById("github-repo-btn"),
    downloadHint: document.getElementById("download-hint"),
    releaseTag: document.getElementById("release-tag"),
    releaseFile: document.getElementById("release-filename"),
    releaseSize: document.getElementById("release-size"),
    releaseDate: document.getElementById("release-date"),
    releaseDownloads: document.getElementById("release-downloads"),
    releaseBody: document.getElementById("release-body"),
    repoInput: document.getElementById("repo-input"),
    repoSyncBtn: document.getElementById("repo-sync-btn"),
    repoCaption: document.getElementById("repo-caption"),
    footerMeta: document.getElementById("footer-sync-meta"),
    copyDanaBtn: document.getElementById("copy-dana-btn"),
    copyDanaFeedback: document.getElementById("copy-dana-feedback"),
    danaNumber: document.getElementById("dana-number"),
    errorPanel: document.getElementById("sync-error-panel"),
    errorTitle: document.getElementById("sync-error-title"),
    errorDetail: document.getElementById("sync-error-detail"),
    errorLog: document.getElementById("sync-error-log"),
    errorRetryBtn: document.getElementById("error-retry-btn"),
    errorHomeBtn: document.getElementById("error-home-btn"),
  };

  let lastRepoAttempt = "";
  const diagnosticLines = [];

  function logDiag(level, message) {
    const line = `[FlowWeb] ${message}`;
    diagnosticLines.push(line);
    if (diagnosticLines.length > 6) diagnosticLines.shift();
    if (level === "error") console.error(line);
    else if (level === "warn") console.warn(line);
    else console.info(line);
  }

  function showErrorPanel(title, detail) {
    el.errorTitle.textContent = title;
    el.errorDetail.textContent = detail;
    el.errorLog.textContent = diagnosticLines.join("\n");
    el.errorPanel.hidden = false;
  }

  function hideErrorPanel() {
    el.errorPanel.hidden = true;
    diagnosticLines.length = 0;
  }

  function isValidSafeGithubUrl(url) {
    return typeof url === "string" && url.startsWith("https://github.com/");
  }

  function formatBytes(bytes) {
    if (!Number.isFinite(bytes) || bytes <= 0) return "—";
    const mb = bytes / (1024 * 1024);
    return `${mb.toFixed(1)} MB`;
  }

  function formatDate(iso) {
    if (!iso) return "—";
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return "—";
    return d.toLocaleDateString("id-ID", {
      day: "2-digit",
      month: "short",
      year: "numeric",
    });
  }

  function setStatus(state, message) {
    el.syncDot.className = "sync-dot";
    if (state === "synced") el.syncDot.classList.add("synced");
    if (state === "error") el.syncDot.classList.add("error");
    el.syncText.textContent = message;
  }

  function computeHomeUrl() {
    const host = window.location.hostname || "";
    const parts = window.location.pathname.split("/").filter(Boolean);
    if (host.endsWith(".github.io") && parts.length >= 1) {
      return `/${parts[0]}/index.html`;
    }
    return "./index.html";
  }

  function detectRepoFromLocation() {
    const params = new URLSearchParams(window.location.search);
    const fromQuery = (params.get("repo") || "").trim();
    if (REPO_PATTERN.test(fromQuery)) return fromQuery;

    const host = window.location.hostname || "";
    const parts = window.location.pathname.split("/").filter(Boolean);
    if (host.endsWith(".github.io") && parts.length >= 1) {
      const owner = host.replace(/\.github\.io$/, "");
      const repo = parts[0];
      const candidate = `${owner}/${repo}`;
      if (REPO_PATTERN.test(candidate)) return candidate;
    }

    const saved = (localStorage.getItem(STORAGE_KEY) || "").trim();
    if (REPO_PATTERN.test(saved)) return saved;
    return "";
  }

  async function loadMetaFile() {
    const metaUrl = "./repo-meta.json";
    try {
      const res = await fetch(metaUrl, { cache: "no-store" });
      if (!res.ok) {
        logDiag("warn", `HTTP ${res.status} saat memuat ${metaUrl}`);
        return null;
      }
      return await res.json();
    } catch (err) {
      logDiag("warn", `Gagal memuat ${metaUrl}: ${err && err.message ? err.message : "network error"}`);
      return null;
    }
  }

  async function syncFromGithub(repo) {
    const clean = (repo || "").trim();
    lastRepoAttempt = clean;
    hideErrorPanel();

    if (!REPO_PATTERN.test(clean)) {
      setStatus("error", "Masukkan repo GitHub (format: username/repo)");
      el.downloadBtn.setAttribute("aria-disabled", "true");
      el.downloadBtn.setAttribute("href", "#");
      el.repoCaption.textContent = "Contoh: bca167430/flow-studio — lalu tekan Sync.";
      return;
    }

    el.repoInput.value = clean;
    const releasesPage = `https://github.com/${clean}/releases/latest`;
    const directApkFallback = `https://github.com/${clean}/releases/latest/download/app-debug.apk`;

    el.githubBtn.setAttribute("href", releasesPage);
    el.downloadBtn.setAttribute("href", directApkFallback);
    el.downloadBtn.setAttribute("aria-disabled", "false");
    el.repoCaption.textContent = `Terhubung ke github.com/${clean}`;
    setStatus("loading", `Menyinkronkan rilis ${clean}...`);

    const endpoints = [
      `https://api.github.com/repos/${clean}/releases/tags/latest-apk`,
      `https://api.github.com/repos/${clean}/releases/latest`,
    ];

    let releaseData = null;
    let saw404 = false;
    for (const url of endpoints) {
      try {
        const res = await fetch(url, {
          headers: { Accept: "application/vnd.github+json" },
          cache: "no-store",
        });
        if (res.ok) {
          releaseData = await res.json();
          logDiag("info", `Berhasil memuat rilis dari ${url}`);
          break;
        }
        if (res.status === 404) saw404 = true;
        logDiag("warn", `HTTP ${res.status} (${res.statusText || "Not Found"}) pada URL: ${url}`);
      } catch (err) {
        logDiag("error", `Network error pada URL: ${url} — ${err && err.message ? err.message : err}`);
      }
    }

    if (!releaseData) {
      setStatus("error", `Rilis ${clean} belum ditemukan / Private`);
      el.releaseTag.textContent = "latest-apk";
      el.releaseBody.textContent =
        "Rilis APK belum tersedia dari GitHub API. Pastikan workflow Build & Publish Android APK sudah berjalan sukses.";
      el.downloadHint.textContent = `Tautan fallback: ${clean}/releases/latest.`;
      showErrorPanel(
        saw404 ? "Rilis APK belum ditemukan (404)" : "Gagal menghubungi GitHub API",
        saw404
          ? "Tag rilis 'latest-apk' belum ada atau repositori bersifat Private. Jalankan workflow GitHub Actions lalu klik Coba Lagi."
          : "Tidak dapat menghubungi api.github.com. Periksa koneksi internet Anda lalu klik Coba Lagi."
      );
      return;
    }

    const assets = Array.isArray(releaseData.assets) ? releaseData.assets : [];
    const apkAsset = assets.find(
      (a) => typeof a.name === "string" && a.name.toLowerCase().endsWith(".apk")
    );

    if (apkAsset && isValidSafeGithubUrl(apkAsset.browser_download_url)) {
      el.downloadBtn.setAttribute("href", apkAsset.browser_download_url);
      el.downloadLabel.textContent = `Download ${apkAsset.name}`;
      el.releaseFile.textContent = apkAsset.name;
      el.releaseSize.textContent = formatBytes(apkAsset.size);
      el.releaseDownloads.textContent = String(apkAsset.download_count ?? 0);
    } else {
      logDiag("warn", `Aset .apk tidak ditemukan di rilis ${releaseData.tag_name || "latest-apk"}`);
      el.releaseFile.textContent = "app-debug.apk";
      el.releaseSize.textContent = "—";
      el.releaseDownloads.textContent = "—";
    }

    if (isValidSafeGithubUrl(releaseData.html_url)) {
      el.githubBtn.setAttribute("href", releaseData.html_url);
    }

    el.releaseTag.textContent = releaseData.tag_name || "latest-apk";
    el.releaseDate.textContent = formatDate(releaseData.published_at || releaseData.created_at);
    el.releaseBody.textContent = (releaseData.body || "Build APK otomatis dari GitHub Actions.").trim();
    el.downloadHint.textContent = `Tersinkronisasi dengan ${clean} (${el.releaseTag.textContent}).`;
    setStatus("synced", `Tersinkronisasi · ${clean}`);
  }

  function setupResourceErrorLogging() {
    window.addEventListener(
      "error",
      (event) => {
        const target = event.target;
        if (target && target !== window) {
          const url = target.src || target.href || "(aset tidak diketahui)";
          logDiag("error", `Aset gagal dimuat (kemungkinan 404): ${url}`);
          showErrorPanel(
            "Ada aset halaman yang gagal dimuat",
            "Salah satu file gambar/CSS/JS tidak ditemukan. Muat ulang halaman atau kembali ke beranda."
          );
        }
      },
      true
    );
  }

  function setupCopyDana() {
    el.copyDanaBtn.addEventListener("click", async () => {
      const value = (el.danaNumber.textContent || "").trim();
      try {
        await navigator.clipboard.writeText(value);
        el.copyDanaFeedback.textContent = "Nomor DANA disalin!";
      } catch {
        const temp = document.createElement("textarea");
        temp.value = value;
        temp.setAttribute("readonly", "");
        temp.style.position = "absolute";
        temp.style.left = "-9999px";
        document.body.appendChild(temp);
        temp.select();
        document.execCommand("copy");
        document.body.removeChild(temp);
        el.copyDanaFeedback.textContent = "Nomor DANA disalin!";
      }
      setTimeout(() => {
        el.copyDanaFeedback.textContent = "";
      }, 2800);
    });
  }

  async function init() {
    setupResourceErrorLogging();
    setupCopyDana();

    el.errorHomeBtn.setAttribute("href", computeHomeUrl());
    el.errorRetryBtn.addEventListener("click", () => {
      if (lastRepoAttempt) syncFromGithub(lastRepoAttempt);
      else window.location.reload();
    });

    el.repoSyncBtn.addEventListener("click", () => {
      const value = (el.repoInput.value || "").trim();
      if (REPO_PATTERN.test(value)) {
        localStorage.setItem(STORAGE_KEY, value);
      }
      syncFromGithub(value);
    });

    el.repoInput.addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        e.preventDefault();
        el.repoSyncBtn.click();
      }
    });

    const meta = await loadMetaFile();
    if (meta && meta.updatedAt) {
      const shaText = meta.sha ? ` · commit ${String(meta.sha).slice(0, 7)}` : "";
      el.footerMeta.textContent = `Sinkron otomatis ${formatDate(meta.updatedAt)}${shaText}`;
    }

    const detected =
      (meta && REPO_PATTERN.test(meta.repo || "") ? meta.repo : "") ||
      detectRepoFromLocation();

    if (detected) {
      await syncFromGithub(detected);
    } else {
      setStatus("idle", "Masukkan repo GitHub Anda untuk sinkronisasi");
      el.repoCaption.textContent = "Isi format username/nama-repo setelah push ke GitHub.";
      el.releaseBody.textContent =
        "Setelah repositori di-push ke GitHub dan GitHub Pages diaktifkan, halaman ini otomatis terhubung ke rilis APK terbaru.";
    }
  }

  init();
})();
