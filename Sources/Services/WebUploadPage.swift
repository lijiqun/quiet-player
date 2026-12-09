import Foundation

enum WebUploadPage {
    static let html: String = #"""
<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>静听 · Wi-Fi 无线传书</title>
  <style>
    :root {
      --bg: #0f1323;
      --card: #181d34;
      --card-2: #202744;
      --border: #2c355c;
      --text: #f3f5ff;
      --muted: #9aa4cb;
      --accent: #6c8eff;
      --accent-hover: #82a0ff;
      --danger: #ff6b7a;
      --ok: #3cd49b;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Microsoft YaHei", sans-serif;
      background: linear-gradient(160deg, #0d1020 0%, #161d38 100%);
      color: var(--text);
      min-height: 100vh;
      padding: 24px 16px 48px;
    }
    .container {
      max-width: 920px;
      margin: 0 auto;
    }
    .header {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      margin-bottom: 18px;
    }
    .title h1 {
      margin: 0;
      font-size: 24px;
      font-weight: 700;
    }
    .title p {
      margin: 4px 0 0;
      color: var(--muted);
      font-size: 13px;
    }
    .card {
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 16px;
      padding: 18px;
      margin-bottom: 16px;
      box-shadow: 0 10px 28px rgba(0, 0, 0, 0.25);
    }
    .toolbar {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
      align-items: center;
      justify-content: space-between;
      margin-bottom: 14px;
    }
    .breadcrumb {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px;
      font-size: 14px;
      color: var(--muted);
    }
    .crumb {
      color: var(--accent);
      cursor: pointer;
      padding: 4px 8px;
      border-radius: 6px;
      background: rgba(108, 142, 255, 0.12);
    }
    .crumb:hover { background: rgba(108, 142, 255, 0.22); }
    .btn-group {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    button {
      border: 1px solid var(--border);
      background: var(--card-2);
      color: var(--text);
      padding: 8px 14px;
      border-radius: 10px;
      font-size: 13px;
      font-weight: 600;
      cursor: pointer;
      transition: background 0.15s, border-color 0.15s;
    }
    button:hover { background: #293257; }
    button.primary {
      background: var(--accent);
      border-color: var(--accent);
      color: #0b1024;
    }
    button.primary:hover { background: var(--accent-hover); }
    button.danger {
      color: var(--danger);
      background: rgba(255, 107, 122, 0.1);
      border-color: rgba(255, 107, 122, 0.35);
      padding: 5px 10px;
      font-size: 12px;
    }
    button.danger:hover { background: rgba(255, 107, 122, 0.22); }
    .dropzone {
      border: 2px dashed var(--border);
      border-radius: 14px;
      padding: 26px 16px;
      text-align: center;
      background: rgba(255, 255, 255, 0.02);
      transition: border-color 0.2s, background 0.2s;
    }
    .dropzone.dragover {
      border-color: var(--accent);
      background: rgba(108, 142, 255, 0.12);
    }
    .dropzone p {
      margin: 6px 0;
      color: var(--muted);
      font-size: 13px;
    }
    .dropzone .main-tip {
      color: var(--text);
      font-size: 15px;
      font-weight: 600;
    }
    .upload-actions {
      margin-top: 14px;
      display: flex;
      justify-content: center;
      flex-wrap: wrap;
      gap: 10px;
    }
    .progress-box {
      display: none;
      margin-top: 14px;
      text-align: left;
      background: var(--card-2);
      border-radius: 10px;
      padding: 12px 14px;
    }
    .progress-box.active { display: block; }
    .progress-head {
      display: flex;
      justify-content: space-between;
      font-size: 13px;
      margin-bottom: 8px;
    }
    .progress-track {
      width: 100%;
      height: 8px;
      border-radius: 99px;
      background: #101426;
      overflow: hidden;
    }
    .progress-bar {
      height: 100%;
      width: 0%;
      background: linear-gradient(90deg, var(--accent), var(--ok));
      transition: width 0.1s linear;
    }
    .list {
      width: 100%;
      border-collapse: collapse;
    }
    .list th, .list td {
      text-align: left;
      padding: 11px 8px;
      border-bottom: 1px solid var(--border);
      font-size: 14px;
    }
    .list th {
      color: var(--muted);
      font-weight: 500;
      font-size: 12px;
    }
    .item-name {
      display: flex;
      align-items: center;
      gap: 8px;
      word-break: break-all;
    }
    .folder-link {
      color: var(--accent);
      cursor: pointer;
      font-weight: 600;
    }
    .folder-link:hover { text-decoration: underline; }
    .empty {
      text-align: center;
      color: var(--muted);
      padding: 32px 0;
      font-size: 14px;
    }
    .toast {
      position: fixed;
      bottom: 20px;
      left: 50%;
      transform: translateX(-50%);
      background: #1f2747;
      border: 1px solid var(--accent);
      color: var(--text);
      padding: 10px 18px;
      border-radius: 999px;
      font-size: 13px;
      display: none;
      z-index: 99;
      box-shadow: 0 8px 24px rgba(0, 0, 0, 0.4);
    }
    .toast.show { display: block; }
  </style>
</head>
<body>
  <div class="container">
    <div class="header">
      <div class="title">
        <h1>静听 · Wi-Fi 无线传书</h1>
        <p>支持格式：MP3、M4A、M4B、WAV、FLAC、AAC、AIFF（上传时请保持 iPad 停留在此页面）</p>
      </div>
      <div class="btn-group">
        <button onclick="createFolder()">+ 新建文件夹</button>
        <button onclick="loadList()">刷新目录</button>
      </div>
    </div>

    <div class="card">
      <div class="toolbar">
        <div class="breadcrumb" id="breadcrumb"></div>
      </div>

      <div class="dropzone" id="dropzone">
        <div class="main-tip">将音频文件或整个文件夹拖拽到这里</div>
        <p>大文件将自动流式写入 iPad，支持保留子文件夹结构</p>
        <div class="upload-actions">
          <button class="primary" onclick="document.getElementById('fileInput').click()">选择音频文件</button>
          <button onclick="document.getElementById('folderInput').click()">选择整个文件夹</button>
        </div>
        <input id="fileInput" type="file" multiple accept=".mp3,.m4a,.m4b,.wav,.flac,.aac,.caf,.aiff,.aif,audio/*" style="display:none" />
        <input id="folderInput" type="file" webkitdirectory directory multiple style="display:none" />

        <div class="progress-box" id="progressBox">
          <div class="progress-head">
            <span id="progressLabel">准备上传...</span>
            <span id="progressPercent">0%</span>
          </div>
          <div class="progress-track">
            <div class="progress-bar" id="progressBar"></div>
          </div>
        </div>
      </div>
    </div>

    <div class="card">
      <table class="list">
        <thead>
          <tr>
            <th>名称</th>
            <th style="width:120px">大小 / 数量</th>
            <th style="width:90px">操作</th>
          </tr>
        </thead>
        <tbody id="fileRows"></tbody>
      </table>
      <div class="empty" id="emptyState" style="display:none">当前文件夹为空，点击上方按钮或拖拽上传音频</div>
    </div>
  </div>

  <div class="toast" id="toast"></div>

  <script>
    var currentPath = "";
    var isUploading = false;
    var ALLOWED_EXTS = ["mp3", "m4a", "m4b", "wav", "flac", "aac", "caf", "aiff", "aif"];

    function showToast(msg) {
      var el = document.getElementById("toast");
      el.textContent = msg;
      el.classList.add("show");
      clearTimeout(el._timer);
      el._timer = setTimeout(function () {
        el.classList.remove("show");
      }, 3200);
    }

    function formatSize(bytes) {
      if (!bytes) return "0 B";
      var units = ["B", "KB", "MB", "GB"];
      var i = 0;
      var val = bytes;
      while (val >= 1024 && i < units.length - 1) {
        val /= 1024;
        i++;
      }
      return val.toFixed(i === 0 ? 0 : 1) + " " + units[i];
    }

    function isAudioName(name) {
      var idx = name.lastIndexOf(".");
      if (idx < 0) return false;
      var ext = name.slice(idx + 1).toLowerCase();
      return ALLOWED_EXTS.indexOf(ext) !== -1;
    }

    function renderBreadcrumb() {
      var box = document.getElementById("breadcrumb");
      box.innerHTML = "";
      var rootSpan = document.createElement("span");
      rootSpan.className = "crumb";
      rootSpan.textContent = "根目录";
      rootSpan.onclick = function () { navigateTo(""); };
      box.appendChild(rootSpan);

      if (!currentPath) return;
      var parts = currentPath.split("/").filter(Boolean);
      var acc = "";
      parts.forEach(function (part) {
        var sep = document.createElement("span");
        sep.textContent = "/";
        box.appendChild(sep);
        acc = acc ? acc + "/" + part : part;
        var target = acc;
        var span = document.createElement("span");
        span.className = "crumb";
        span.textContent = part;
        span.onclick = function () { navigateTo(target); };
        box.appendChild(span);
      });
    }

    function navigateTo(path) {
      currentPath = path || "";
      loadList();
    }

    function loadList() {
      renderBreadcrumb();
      fetch("/api/list?path=" + encodeURIComponent(currentPath))
        .then(function (res) { return res.json(); })
        .then(function (data) {
          if (data.error) {
            showToast(data.error);
            return;
          }
          renderRows(data.folders || [], data.tracks || []);
        })
        .catch(function () {
          showToast("无法连接到 iPad，请确认在同一 Wi-Fi 且 App 未退到后台");
        });
    }

    function renderRows(folders, tracks) {
      var tbody = document.getElementById("fileRows");
      var empty = document.getElementById("emptyState");
      tbody.innerHTML = "";

      if (folders.length === 0 && tracks.length === 0) {
        empty.style.display = "block";
        return;
      }
      empty.style.display = "none";

      folders.forEach(function (f) {
        var tr = document.createElement("tr");
        var tdName = document.createElement("td");
        var wrap = document.createElement("div");
        wrap.className = "item-name";
        var icon = document.createElement("span");
        icon.textContent = "📁";
        var link = document.createElement("span");
        link.className = "folder-link";
        link.textContent = f.name;
        link.onclick = function () { navigateTo(f.relativePath); };
        wrap.appendChild(icon);
        wrap.appendChild(link);
        tdName.appendChild(wrap);

        var tdSize = document.createElement("td");
        tdSize.textContent = f.trackCount + " 首音频";

        var tdOp = document.createElement("td");
        var delBtn = document.createElement("button");
        delBtn.className = "danger";
        delBtn.textContent = "删除";
        delBtn.onclick = function () { deleteItem(f.relativePath, f.name); };
        tdOp.appendChild(delBtn);

        tr.appendChild(tdName);
        tr.appendChild(tdSize);
        tr.appendChild(tdOp);
        tbody.appendChild(tr);
      });

      tracks.forEach(function (t) {
        var tr = document.createElement("tr");
        var tdName = document.createElement("td");
        var wrap = document.createElement("div");
        wrap.className = "item-name";
        var icon = document.createElement("span");
        icon.textContent = "🎵";
        var text = document.createElement("span");
        text.textContent = t.fileName;
        wrap.appendChild(icon);
        wrap.appendChild(text);
        tdName.appendChild(wrap);

        var tdSize = document.createElement("td");
        tdSize.textContent = formatSize(t.fileSize);

        var tdOp = document.createElement("td");
        var delBtn = document.createElement("button");
        delBtn.className = "danger";
        delBtn.textContent = "删除";
        delBtn.onclick = function () { deleteItem(t.relativePath, t.fileName); };
        tdOp.appendChild(delBtn);

        tr.appendChild(tdName);
        tr.appendChild(tdSize);
        tr.appendChild(tdOp);
        tbody.appendChild(tr);
      });
    }

    function createFolder() {
      var name = prompt("请输入新文件夹名称：");
      if (!name) return;
      name = name.trim();
      if (!name) return;

      fetch("/api/mkdir", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ path: currentPath, name: name })
      })
        .then(function (res) { return res.json(); })
        .then(function (data) {
          if (data.error) {
            showToast(data.error);
          } else {
            showToast("文件夹已创建");
            loadList();
          }
        })
        .catch(function () { showToast("创建失败"); });
    }

    function deleteItem(relPath, displayName) {
      if (!confirm("确定要删除 “" + displayName + "” 吗？")) return;
      fetch("/api/delete", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ relativePath: relPath })
      })
        .then(function (res) { return res.json(); })
        .then(function (data) {
          if (data.error) {
            showToast(data.error);
          } else {
            showToast("已删除");
            loadList();
          }
        })
        .catch(function () { showToast("删除失败"); });
    }

    function uploadSingleFile(file, relFilename, index, total) {
      return new Promise(function (resolve, reject) {
        var xhr = new XMLHttpRequest();
        var url = "/api/upload?path=" + encodeURIComponent(currentPath) +
                  "&filename=" + encodeURIComponent(relFilename);
        xhr.open("POST", url, true);
        xhr.setRequestHeader("Content-Type", "application/octet-stream");

        xhr.upload.onprogress = function (evt) {
          if (evt.lengthComputable) {
            var pct = Math.round((evt.loaded / evt.total) * 100);
            document.getElementById("progressLabel").textContent =
              "正在上传 (" + (index + 1) + "/" + total + ")：" + relFilename;
            document.getElementById("progressPercent").textContent = pct + "%";
            document.getElementById("progressBar").style.width = pct + "%";
          }
        };

        xhr.onload = function () {
          if (xhr.status >= 200 && xhr.status < 300) {
            resolve();
          } else {
            var errMsg = "上传失败";
            try {
              var parsed = JSON.parse(xhr.responseText);
              if (parsed.error) errMsg = parsed.error;
            } catch (e) {}
            reject(new Error(errMsg));
          }
        };

        xhr.onerror = function () {
          reject(new Error("网络中断"));
        };

        xhr.send(file);
      });
    }

    async function enqueueUploads(items) {
      if (isUploading) {
        showToast("当前正在上传中，请稍候");
        return;
      }
      var validItems = items.filter(function (item) {
        return isAudioName(item.relativeName);
      });
      if (validItems.length === 0) {
        showToast("没有检测到支持的音频文件");
        return;
      }

      isUploading = true;
      var box = document.getElementById("progressBox");
      box.classList.add("active");
      var success = 0;
      var failed = 0;

      for (var i = 0; i < validItems.length; i++) {
        try {
          await uploadSingleFile(validItems[i].file, validItems[i].relativeName, i, validItems.length);
          success++;
        } catch (err) {
          failed++;
        }
      }

      isUploading = false;
      box.classList.remove("active");
      document.getElementById("progressBar").style.width = "0%";
      showToast("上传完成：成功 " + success + " 个" + (failed > 0 ? "，失败 " + failed + " 个" : ""));
      loadList();
    }

    document.getElementById("fileInput").addEventListener("change", function (e) {
      var files = Array.from(e.target.files || []);
      var items = files.map(function (f) {
        return { file: f, relativeName: f.name };
      });
      e.target.value = "";
      enqueueUploads(items);
    });

    document.getElementById("folderInput").addEventListener("change", function (e) {
      var files = Array.from(e.target.files || []);
      var items = files.map(function (f) {
        return { file: f, relativeName: f.webkitRelativePath || f.name };
      });
      e.target.value = "";
      enqueueUploads(items);
    });

    function readEntryFiles(entry, prefix) {
      return new Promise(function (resolve) {
        if (entry.isFile) {
          entry.file(function (file) {
            var rel = prefix ? prefix + "/" + file.name : file.name;
            resolve([{ file: file, relativeName: rel }]);
          }, function () { resolve([]); });
        } else if (entry.isDirectory) {
          var reader = entry.createReader();
          var allEntries = [];
          function readBatch() {
            reader.readEntries(async function (entries) {
              if (!entries.length) {
                var results = [];
                var nextPrefix = prefix ? prefix + "/" + entry.name : entry.name;
                for (var i = 0; i < allEntries.length; i++) {
                  var sub = await readEntryFiles(allEntries[i], nextPrefix);
                  results = results.concat(sub);
                }
                resolve(results);
              } else {
                allEntries = allEntries.concat(entries);
                readBatch();
              }
            }, function () { resolve([]); });
          }
          readBatch();
        } else {
          resolve([]);
        }
      });
    }

    var dropzone = document.getElementById("dropzone");
    dropzone.addEventListener("dragover", function (e) {
      e.preventDefault();
      dropzone.classList.add("dragover");
    });
    dropzone.addEventListener("dragleave", function () {
      dropzone.classList.remove("dragover");
    });
    dropzone.addEventListener("drop", async function (e) {
      e.preventDefault();
      dropzone.classList.remove("dragover");
      var dtItems = Array.from(e.dataTransfer.items || []);
      var collected = [];
      for (var i = 0; i < dtItems.length; i++) {
        var item = dtItems[i];
        if (item.webkitGetAsEntry) {
          var entry = item.webkitGetAsEntry();
          if (entry) {
            var res = await readEntryFiles(entry, "");
            collected = collected.concat(res);
            continue;
          }
        }
        var f = item.getAsFile && item.getAsFile();
        if (f) {
          collected.push({ file: f, relativeName: f.name });
        }
      }
      enqueueUploads(collected);
    });

    loadList();
  </script>
</body>
</html>
"""#
}
