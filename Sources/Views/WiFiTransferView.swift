import SwiftUI
import UIKit

struct WiFiTransferView: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var wifiServer: WiFiTransferServer

    @State private var copiedAddress = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Toggle(
                        "开启 Wi-Fi 无线传书",
                        isOn: Binding(
                            get: { wifiServer.isRunning },
                            set: { enabled in
                                if enabled {
                                    wifiServer.start()
                                } else {
                                    wifiServer.stop()
                                }
                            }
                        )
                    )

                    if wifiServer.isRunning, let urlString = wifiServer.serverURLString {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("在电脑或手机浏览器打开以下地址：")
                                .font(.caption)
                                .foregroundStyle(.secondary)

                            Text(urlString)
                                .font(.title2.bold().monospaced())
                                .foregroundStyle(Color.accentColor)
                                .textSelection(.enabled)

                            Button {
                                UIPasteboard.general.string = urlString
                                copiedAddress = true
                                DispatchQueue.main.asyncAfter(deadline: .now() + 2) {
                                    copiedAddress = false
                                }
                            } label: {
                                Label(
                                    copiedAddress ? "已复制地址" : "复制 HTTP 地址",
                                    systemImage: copiedAddress ? "checkmark" : "doc.on.doc"
                                )
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .padding(.vertical, 6)
                    }

                    if let err = wifiServer.lastError {
                        Text(err)
                            .font(.footnote)
                            .foregroundStyle(.red)
                    }
                } header: {
                    Text("局域网 HTTP 服务")
                } footer: {
                    Text("请确保电脑与 iPad 连接同一个 Wi-Fi。开启传书期间会自动保持屏幕常亮，传输完成后可关闭服务。")
                }

                Section("使用说明") {
                    Label("1. 确保 iPad 与电脑处于同一 Wi-Fi 网络。", systemImage: "1.circle")
                    Label("2. 打开上方开关，首次使用请允许“本地网络”权限。", systemImage: "2.circle")
                    Label("3. 在电脑浏览器输入上方 http:// 地址即可建文件夹、传单集或拖入整文件夹。", systemImage: "3.circle")
                }
                .font(.subheadline)

                Section("传输统计（本次已接收 \(wifiServer.uploadedCount) 个文件）") {
                    if wifiServer.recentLogs.isEmpty {
                        Text("暂无传输记录")
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(wifiServer.recentLogs) { entry in
                            HStack(alignment: .top, spacing: 8) {
                                Image(systemName: entry.isError ? "exclamationmark.triangle.fill" : "arrow.down.circle.fill")
                                    .foregroundStyle(entry.isError ? .red : .green)
                                    .font(.caption)
                                    .padding(.top, 2)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(entry.message)
                                        .font(.footnote)
                                    Text(entry.timestamp, style: .time)
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Wi-Fi 无线传书")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
            .onAppear {
                if !wifiServer.isRunning {
                    wifiServer.start()
                }
            }
        }
    }
}
