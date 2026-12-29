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
  };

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
    try {
      const res = await fetch("./repo-meta.json", { cache: "no-store" });
      if (!res.ok) return null;
      return await res.json();
    } catch {
      return null;
    }
  }

  async function syncFromGithub(repo) {
    const clean = (repo || "").trim();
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
    for (const url of endpoints) {
      try {
        const res = await fetch(url, {
          headers: { Accept: "application/vnd.github+json" },
          cache: "no-store",
        });
        if (res.ok) {
          releaseData = await res.json();
          break;
        }
      } catch {
        // Try next endpoint
      }
    }

    if (!releaseData) {
      setStatus("idle", `Siap diunduh (tautan langsung ${clean})`);
      el.releaseTag.textContent = "latest-apk";
      el.releaseBody.textContent =
        "Info detail API GitHub tidak dapat dimuat (kemungkinan repo berstatus Private atau rilis belum selesai dibangun). Gunakan tombol Download untuk membuka rilis langsung di GitHub.";
      el.downloadHint.textContent = `Tautan fallback aktif ke ${clean}/releases/latest.`;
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
    setupCopyDana();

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
