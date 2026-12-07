package ru.playsoftware.j2meloader.online;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.util.List;

import ru.playsoftware.j2meloader.MainActivity;
import ru.playsoftware.j2meloader.R;

/**
 * 下载期间的前台服务：让通知栏一直有一条“正在下载 x%”的进度通知，
 * 也顺带把进程优先级提上去，用户切到别的 App 后下载不会被系统直接回收。
 *
 * 生命周期由 DownloadCenter 控制：队里有活动任务就 start，队列空了就 stop。
 */
public class DownloadService extends Service implements DownloadCenter.Listener {

	private static final String TAG = "DownloadService";
	private static final String CHANNEL_ID = "online_downloading";
	private static final int NOTIFY_ID = 4205;

	private static volatile boolean running;

	private boolean foregroundStarted;

	/** 队列里有活动任务时调用；已在运行则什么都不做 */
	public static void start(Context context) {
		if (running) {
			return;
		}
		try {
			ContextCompat.startForegroundService(context,
					new Intent(context, DownloadService.class));
		} catch (Exception e) {
			// Android 12+ 后台启动前台服务受限，失败就退回普通后台下载
			Log.w(TAG, "can't start foreground service", e);
		}
	}

	/** 队列空了调用，通知一并撤掉 */
	public static void stop(Context context) {
		if (!running) {
			return;
		}
		try {
			context.stopService(new Intent(context, DownloadService.class));
		} catch (Exception e) {
			Log.w(TAG, "can't stop service", e);
		}
	}

	@Nullable
	@Override
	public IBinder onBind(Intent intent) {
		return null;
	}

	@Override
	public void onCreate() {
		super.onCreate();
		running = true;
		createChannel();
	}

	@Override
	public int onStartCommand(Intent intent, int flags, int startId) {
		if (!foregroundStarted) {
			try {
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
					startForeground(NOTIFY_ID, build(null, 0, 0),
							ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
				} else {
					startForeground(NOTIFY_ID, build(null, 0, 0));
				}
				foregroundStarted = true;
			} catch (Exception e) {
				// 没给通知权限时 startForeground 可能被拒，直接退出，下载仍在内存里继续
				Log.w(TAG, "startForeground failed", e);
				stopSelf();
				return START_NOT_STICKY;
			}
		}
		DownloadCenter.get(this).addListener(this);
		refresh();
		return START_NOT_STICKY;
	}

	@Override
	public void onDestroy() {
		DownloadCenter.get(this).removeListener(this);
		if (foregroundStarted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
			stopForeground(STOP_FOREGROUND_REMOVE);
		} else {
			//noinspection deprecation
			stopForeground(true);
		}
		NotificationManagerCompat.from(this).cancel(NOTIFY_ID);
		running = false;
		super.onDestroy();
	}

	@Override
	public void onUpdate(DownloadRecord record) {
		refresh();
	}

	@Override
	public void onCompleted(DownloadRecord record, java.io.File file) {
		refresh();
	}

	/** 按当前队列状态重画通知；队列空了就收工 */
	private void refresh() {
		List<DownloadRecord> snapshot = DownloadCenter.get(this).snapshot();
		int active = 0;
		int queued = 0;
		DownloadRecord running = null;
		for (DownloadRecord r : snapshot) {
			if (r.state == DownloadCenter.STATE_RUNNING) {
				active++;
				if (running == null) {
					running = r;
				}
			} else if (r.state == DownloadCenter.STATE_QUEUED) {
				active++;
				queued++;
			}
		}
		if (active == 0) {
			stopSelf();
			return;
		}
		Notification notification = build(running, active, queued);
		try {
			NotificationManagerCompat.from(this).notify(NOTIFY_ID, notification);
		} catch (SecurityException ignored) {
			// 通知权限被收回，服务继续跑，界面里仍然看得到进度
		}
	}

	private Notification build(DownloadRecord running, int active, int queued) {
		Intent intent = new Intent(this, MainActivity.class);
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
		int flags = PendingIntent.FLAG_UPDATE_CURRENT;
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			flags |= PendingIntent.FLAG_IMMUTABLE;
		}
		PendingIntent pending = PendingIntent.getActivity(this, NOTIFY_ID, intent, flags);

		NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
				.setSmallIcon(R.drawable.ic_download)
				.setContentTitle(getString(R.string.online_downloading_title))
				.setContentIntent(pending)
				.setOngoing(true)
				.setOnlyAlertOnce(true)
				.setPriority(NotificationCompat.PRIORITY_LOW)
				.setShowWhen(false);

		int percent = running == null ? -1 : running.percent();
		String title = running == null ? null : running.title;
		if (percent >= 0) {
			builder.setProgress(100, percent, false)
					.setContentText(getString(R.string.online_downloading_text, title, percent, active));
		} else {
			builder.setProgress(0, 0, true)
					.setContentText(getString(R.string.online_downloading_text_unknown,
							title == null ? "" : title, active));
		}
		return builder.build();
	}

	private void createChannel() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
			return;
		}
		NotificationManager manager = getSystemService(NotificationManager.class);
		if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) {
			return;
		}
		NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
				getString(R.string.online_downloading_channel),
				NotificationManager.IMPORTANCE_LOW);
		channel.setDescription(getString(R.string.online_downloading_channel_desc));
		channel.setShowBadge(false);
		manager.createNotificationChannel(channel);
	}
}
