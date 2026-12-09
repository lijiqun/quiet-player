import SwiftUI
import UniformTypeIdentifiers

struct LibraryView: View {
    let folderPath: String
    let folderTitle: String
    let onOpenWiFiTransfer: () -> Void

    @EnvironmentObject private var progressStore: ProgressStore
    @EnvironmentObject private var libraryManager: LibraryManager
    @EnvironmentObject private var playerManager: AudioPlayerManager

    @State private var folders: [LibraryFolder] = []
    @State private var tracks: [AudioTrack] = []

    @State private var showNewFolderAlert = false
    @State private var newFolderName = ""

    @State private var renameTarget: RenameTarget?

    @State private var showAudioImporter = false
    @State private var showFolderImporter = false
    @State private var importFeedback: String?
    @State private var errorAlertMessage: String?

    private struct RenameTarget: Identifiable {
        var id: String { relativePath }
        let relativePath: String
        let currentName: String
        let isDirectory: Bool
    }

    var body: some View {
        List {
            if folderPath.isEmpty, let resumeTrack = resolveGlobalResumeTrack() {
                Section("继续播放") {
                    ResumeBannerRow(
                        track: resumeTrack,
                        progress: progressStore.progress(for: resumeTrack.relativePath),
                        isCurrentlyPlaying: playerManager.currentTrack?.relativePath == resumeTrack.relativePath && playerManager.isPlaying
                    ) {
                        let siblings = libraryManager.siblingTracks(for: resumeTrack)
                        playerManager.playTrack(resumeTrack, in: siblings)
                    }
                }
            } else if !folderPath.isEmpty, let folderResume = resolveFolderResumeTrack() {
                Section("本目录上次听到") {
                    ResumeBannerRow(
                        track: folderResume,
                        progress: progressStore.progress(for: folderResume.relativePath),
                        isCurrentlyPlaying: playerManager.currentTrack?.relativePath == folderResume.relativePath && playerManager.isPlaying
                    ) {
                        playerManager.playTrack(folderResume, in: tracks)
                    }
                }
            }

            if !folders.isEmpty {
                Section("文件夹（\(folders.count)）") {
                    ForEach(folders) { folder in
                        NavigationLink {
                            LibraryView(
                                folderPath: folder.relativePath,
                                folderTitle: folder.name,
                                onOpenWiFiTransfer: onOpenWiFiTransfer
                            )
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "folder.fill")
                                    .font(.title2)
                                    .foregroundStyle(Color.accentColor)
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(folder.name)
                                        .font(.body.weight(.medium))
                                        .lineLimit(1)
                                    Text(folderSubtitle(folder))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .padding(.vertical, 4)
                        }
                        .contextMenu {
                            Button {
                                renameTarget = RenameTarget(
                                    relativePath: folder.relativePath,
                                    currentName: folder.name,
                                    isDirectory: true
                                )
                            } label: {
                                Label("重命名", systemImage: "pencil")
                            }
                            Button(role: .destructive) {
                                deleteItem(relativePath: folder.relativePath)
                            } label: {
                                Label("删除文件夹", systemImage: "trash")
                            }
                        }
                        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                            Button(role: .destructive) {
                                deleteItem(relativePath: folder.relativePath)
                            } label: {
                                Label("删除", systemImage: "trash")
                            }
                        }
                    }
                }
            }

            Section {
                if folders.isEmpty && tracks.isEmpty {
                    emptyPlaceholderView
                } else {
                    ForEach(tracks) { track in
                        TrackRowView(
                            track: track,
                            progress: progressStore.progress(for: track.relativePath),
                            durationOverride: libraryManager.cachedDurations[track.relativePath],
                            isCurrent: playerManager.currentTrack?.relativePath == track.relativePath,
                            isPlaying: playerManager.currentTrack?.relativePath == track.relativePath && playerManager.isPlaying
                        ) {
                            if playerManager.currentTrack?.relativePath == track.relativePath {
                                playerManager.togglePlayPause()
                            } else {
                                playerManager.playTrack(track, in: tracks)
                            }
                        }
                        .contextMenu {
                            Button {
                                progressStore.toggleCompleted(
                                    relativePath: track.relativePath,
                                    duration: libraryManager.cachedDurations[track.relativePath] ?? track.duration
                                )
                            } label: {
                                let completed = progressStore.progress(for: track.relativePath)?.isCompleted ?? false
                                Label(completed ? "标记为未听完" : "标记为已听完", systemImage: completed ? "circle" : "checkmark.circle")
                            }
                            Button {
                                renameTarget = RenameTarget(
                                    relativePath: track.relativePath,
                                    currentName: track.title,
                                    isDirectory: false
                                )
                            } label: {
                                Label("重命名", systemImage: "pencil")
                            }
                            Button(role: .destructive) {
                                deleteItem(relativePath: track.relativePath)
                            } label: {
                                Label("删除音频", systemImage: "trash")
                            }
                        }
                        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                            Button(role: .destructive) {
                                deleteItem(relativePath: track.relativePath)
                            } label: {
                                Label("删除", systemImage: "trash")
                            }
                        }
                    }
                }
            } header: {
                if !tracks.isEmpty {
                    Text("音频（\(tracks.count)）")
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle(folderTitle)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    onOpenWiFiTransfer()
                } label: {
                    Label("Wi-Fi 传书", systemImage: "wifi")
                }

                Menu {
                    Button {
                        newFolderName = ""
                        showNewFolderAlert = true
                    } label: {
                        Label("新建文件夹", systemImage: "folder.badge.plus")
                    }
                    Button {
                        showAudioImporter = true
                    } label: {
                        Label("从“文件”导入音频", systemImage: "doc.badge.plus")
                    }
                    Button {
                        showFolderImporter = true
                    } label: {
                        Label("从“文件”导入整个文件夹", systemImage: "folder")
                    }
                } label: {
                    Label("添加", systemImage: "plus.circle")
                }
            }
        }
        .background(
            Color.clear
                .fileImporter(
                    isPresented: $showAudioImporter,
                    allowedContentTypes: AudioFileFormat.supportedContentTypes,
                    allowsMultipleSelection: true
                ) { result in
                    handleImportResult(result)
                }
        )
        .background(
            Color.clear
                .fileImporter(
                    isPresented: $showFolderImporter,
                    allowedContentTypes: [.folder],
                    allowsMultipleSelection: true
                ) { result in
                    handleImportResult(result)
                }
        )
        .alert("新建文件夹", isPresented: $showNewFolderAlert) {
            TextField("请输入文件夹名称", text: $newFolderName)
            Button("取消", role: .cancel) {}
            Button("创建") {
                do {
                    try libraryManager.createFolder(name: newFolderName, in: folderPath)
                    reload()
                } catch {
                    errorAlertMessage = error.localizedDescription
                }
            }
        }
        .sheet(item: $renameTarget) { target in
            RenameItemSheet(
                title: target.isDirectory ? "重命名文件夹" : "重命名音频",
                initialName: target.currentName,
                onConfirm: { updated in
                    do {
                        try libraryManager.renameItem(relativePath: target.relativePath, newName: updated)
                        reload()
                    } catch {
                        errorAlertMessage = error.localizedDescription
                    }
                }
            )
            .presentationDetents([.height(220)])
        }
        .alert("提示", isPresented: Binding(
            get: { errorAlertMessage != nil || importFeedback != nil },
            set: { newVal in
                if !newVal {
                    errorAlertMessage = nil
                    importFeedback = nil
                }
            }
        )) {
            Button("好", role: .cancel) {}
        } message: {
            Text(errorAlertMessage ?? importFeedback ?? "")
        }
        .onAppear {
            reload()
        }
        .onChange(of: libraryManager.revision) { _ in
            reload()
        }
    }

    private var emptyPlaceholderView: some View {
        VStack(spacing: 14) {
            Image(systemName: "headphones.circle")
                .font(.system(size: 52))
                .foregroundStyle(.secondary)
            Text("当前文件夹暂无音频")
                .font(.headline)
            Text("可通过右上角“Wi-Fi 传书”从电脑浏览器批量上传，或点击“+”从「文件」App 导入音频与文件夹。")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 12)
            HStack(spacing: 12) {
                Button {
                    onOpenWiFiTransfer()
                } label: {
                    Label("Wi-Fi 传书", systemImage: "wifi")
                }
                .buttonStyle(.borderedProminent)

                Button {
                    showAudioImporter = true
                } label: {
                    Label("导入音频", systemImage: "doc.badge.plus")
                }
                .buttonStyle(.bordered)
            }
            .padding(.top, 4)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 36)
        .listRowBackground(Color.clear)
    }

    private func reload() {
        let content = libraryManager.listContents(relativeFolderPath: folderPath)
        folders = content.folders
        tracks = content.tracks
        libraryManager.ensureDurationsLoaded(for: content.tracks)
    }

    private func deleteItem(relativePath: String) {
        do {
            try libraryManager.deleteItem(relativePath: relativePath)
            reload()
        } catch {
            errorAlertMessage = error.localizedDescription
        }
    }

    private func handleImportResult(_ result: Result<[URL], Error>) {
        switch result {
        case .success(let urls):
            guard !urls.isEmpty else { return }
            Task {
                let res = await libraryManager.importURLs(urls, into: folderPath)
                reload()
                if res.errors.isEmpty {
                    importFeedback = "已成功导入 \(res.importedCount) 个音频文件。"
                } else {
                    importFeedback = "成功导入 \(res.importedCount) 个文件；部分跳过：\(res.errors.prefix(3).joined(separator: "；"))"
                }
            }
        case .failure(let error):
            errorAlertMessage = "导入失败：\(error.localizedDescription)"
        }
    }

    private func folderSubtitle(_ folder: LibraryFolder) -> String {
        if folder.subfolderCount > 0 {
            return "\(folder.subfolderCount) 个子文件夹 · \(folder.trackCount) 首音频"
        }
        return "\(folder.trackCount) 首音频"
    }

    private func resolveGlobalResumeTrack() -> AudioTrack? {
        guard let lastPath = progressStore.lastPlayedPath() else { return nil }
        return libraryManager.track(at: lastPath)
    }

    private func resolveFolderResumeTrack() -> AudioTrack? {
        guard let path = progressStore.lastTrackPath(in: folderPath) else { return nil }
        return tracks.first(where: { $0.relativePath == path })
    }
}

private struct ResumeBannerRow: View {
    let track: AudioTrack
    let progress: TrackProgress?
    let isCurrentlyPlaying: Bool
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 12) {
                Image(systemName: isCurrentlyPlaying ? "pause.circle.fill" : "play.circle.fill")
                    .font(.system(size: 32))
                    .foregroundStyle(Color.accentColor)

                VStack(alignment: .leading, spacing: 3) {
                    Text(track.title)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        Text(track.displayFolderName)
                        if let progress, progress.position > 1 {
                            Text("· 已听 \(formatDuration(progress.position))")
                        }
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }

                Spacer()
            }
            .padding(.vertical, 2)
        }
    }
}

private struct TrackRowView: View {
    let track: AudioTrack
    let progress: TrackProgress?
    let durationOverride: Double?
    let isCurrent: Bool
    let isPlaying: Bool
    let onTap: () -> Void

    private var effectiveDuration: Double {
        durationOverride ?? track.duration ?? progress?.duration ?? 0
    }

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 12) {
                ZStack {
                    RoundedRectangle(cornerRadius: 8)
                        .fill(isCurrent ? Color.accentColor.opacity(0.18) : Color.secondary.opacity(0.12))
                        .frame(width: 40, height: 40)
                    Image(systemName: isCurrent ? (isPlaying ? "waveform" : "pause.fill") : "music.note")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(isCurrent ? Color.accentColor : .secondary)
                }

                VStack(alignment: .leading, spacing: 5) {
                    HStack {
                        Text(track.title)
                            .font(.body.weight(isCurrent ? .semibold : .regular))
                            .foregroundStyle(isCurrent ? Color.accentColor : .primary)
                            .lineLimit(2)

                        Spacer(minLength: 6)

                        if progress?.isCompleted == true {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.caption)
                                .foregroundStyle(.green)
                        }
                    }

                    HStack(spacing: 8) {
                        if effectiveDuration > 0 {
                            if let progress, !progress.isCompleted, progress.position > 1 {
                                Text("\(formatDuration(progress.position)) / \(formatDuration(effectiveDuration))")
                            } else {
                                Text(formatDuration(effectiveDuration))
                            }
                        }
                        Text(formatBytes(track.fileSize))
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)

                    if let progress, !progress.isCompleted, effectiveDuration > 0, progress.position > 1 {
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule()
                                    .fill(Color.secondary.opacity(0.2))
                                Capsule()
                                    .fill(Color.accentColor)
                                    .frame(width: geo.size.width * min(max(progress.position / effectiveDuration, 0), 1))
                            }
                        }
                        .frame(height: 3)
                    }
                }
            }
            .padding(.vertical, 3)
        }
    }
}

private struct RenameItemSheet: View {
    let title: String
    let initialName: String
    let onConfirm: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var nameText: String = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("新名称") {
                    TextField("请输入名称", text: $nameText)
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") {
                        onConfirm(nameText)
                        dismiss()
                    }
                    .disabled(nameText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                nameText = initialName
            }
        }
    }
}
