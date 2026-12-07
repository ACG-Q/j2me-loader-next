package ru.playsoftware.j2meloader.online;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import ru.playsoftware.j2meloader.MainActivity;
import ru.playsoftware.j2meloader.R;

/**
 * 后台下载完成时的提醒。
 *
 * Android 10+ 不允许后台直接弹 Activity/Dialog，所以后台场景用一条可点击的通知，
 * 点开回到 App 后由 MainActivity 补弹安装对话框；前台场景不走这里，直接弹对话框。
 */
public final class InstallNotifier {

	private static final String CHANNEL_ID = "online_downloads";
	private static final int NOTIFICATION_ID = 4201;

	private InstallNotifier() {
	}

	private static void ensureChannel(Context context) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
			return;
		}
		NotificationManager manager = context.getSystemService(NotificationManager.class);
		if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) {
			return;
		}
		NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
				context.getString(R.string.online_notification_channel),
				NotificationManager.IMPORTANCE_HIGH);
		channel.setDescription(context.getString(R.string.online_notification_channel_desc));
		manager.createNotificationChannel(channel);
	}

	public static boolean canNotify(Context context) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
				&& ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
				!= PackageManager.PERMISSION_GRANTED) {
			return false;
		}
		if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
			return false;
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			NotificationManager manager = context.getSystemService(NotificationManager.class);
			if (manager != null) {
				NotificationChannel channel = manager.getNotificationChannel(CHANNEL_ID);
				if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
					return false;
				}
			}
		}
		return true;
	}

	/** 后台下载完成：提示“点此安装” */
	public static void notifyReady(Context context, int count) {
		if (!canNotify(context)) {
			return;
		}
		ensureChannel(context);
		Intent intent = new Intent(context, MainActivity.class);
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
		int flags = PendingIntent.FLAG_UPDATE_CURRENT;
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			flags |= PendingIntent.FLAG_IMMUTABLE;
		}
		PendingIntent pending = PendingIntent.getActivity(context, NOTIFICATION_ID, intent, flags);
		NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
				.setSmallIcon(R.drawable.ic_download)
				.setContentTitle(context.getString(R.string.online_notification_title))
				.setContentText(context.getResources().getQuantityString(
						R.plurals.online_notification_text, count, count))
				.setPriority(NotificationCompat.PRIORITY_HIGH)
				.setAutoCancel(true)
				.setContentIntent(pending);
		try {
			NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
		} catch (SecurityException ignored) {
			// 权限被系统收回时静默降级：下次进 App 仍会补弹安装框
		}
	}

	public static void cancel(Context context) {
		NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
	}
}
