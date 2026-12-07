package ru.playsoftware.j2meloader.online;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.fragment.app.FragmentManager;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 把"下载完成"收敛成"批量安装"。
 *
 * 单个下载完成不立刻弹窗：先攒进 pending，等队列里没有进行中的任务再一次性弹出
 * BatchInstallerDialog。否则批量下载 10 个会连弹 10 次对话框。
 */
public final class InstallCoordinator implements DownloadCenter.Listener {

	private static final long FLUSH_DELAY_MS = 300;
	private static final long RETRY_DELAY_MS = 600;

	private final android.content.Context context;
	private final FragmentManager fragmentManager;
	private final DownloadCenter center;
	private final Handler main = new Handler(Looper.getMainLooper());
	private boolean scheduled;

	public InstallCoordinator(Context context, FragmentManager fragmentManager) {
		this.context = context.getApplicationContext();
		this.center = DownloadCenter.get(context);
		this.fragmentManager = fragmentManager;
	}

	public void start() {
		center.addListener(this);
	}

	public void stop() {
		center.removeListener(this);
		main.removeCallbacksAndMessages(null);
	}

	/** 批量入队后调用，保证"全部下完才弹一次" */
	public void scheduleFlush() {
		schedule(FLUSH_DELAY_MS);
	}

	private void schedule(long delay) {
		if (scheduled) {
			return;
		}
		scheduled = true;
		main.postDelayed(() -> {
			scheduled = false;
			flush();
		}, delay);
	}

	private void flush() {
		if (!ru.playsoftware.j2meloader.EmulatorApplication.isAppForeground()) {
			// 后台不弹窗（系统也不允许），下载完成时已经发过通知
			return;
		}
		for (DownloadRecord record : center.snapshot()) {
			if (record.isActive()) {
				schedule(RETRY_DELAY_MS);
				return;
			}
		}

		if (fragmentManager.isStateSaved() || fragmentManager.isDestroyed()) {
			// 现在不能弹窗：保留 pending，等下一次刷新，别把下载结果丢掉
			schedule(RETRY_DELAY_MS);
			return;
		}
		List<File> files = PendingInstalls.take(context);
		if (files.isEmpty()) {
			return;
		}
		OnlineInstaller.showInstallDialog(fragmentManager, files);
	}

	@Override
	public void onUpdate(DownloadRecord record) {
	}

	@Override
	public void onCompleted(DownloadRecord record, File file) {
		// 文件已经由 DownloadCenter 写进 PendingInstalls，这里只需要安排一次弹窗
		schedule(FLUSH_DELAY_MS);
	}
}
