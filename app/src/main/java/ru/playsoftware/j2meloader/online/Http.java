package ru.playsoftware.j2meloader.online;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * HTTP 基础设施（替换上一版）。
 *
 * 关键点：站点返回的 jarUrl / iconUrl 已经是百分号编码的路径（%E2%99%A8...），
 * 任何"重新编码"都会变成 %25E2%25... 从而 404。
 * 所以统一用 new URL(String) 直接透传原始字符串，不做任何 encode。
 *
 * 实测结论（java.iwkk.cn）：请求 Range: bytes=0-99 仍返回 200 与完整 60655 字节，
 * 说明服务端**不支持断点续传**。因此这里的策略是：
 *   1) 只有本地已有部分文件时才尝试 Range；
 *   2) 如果响应码不是 206，就截断重下（不能盲目 append，否则文件会损坏）；
 *   3) 把 rangeIgnored 报给上层，由上层按 host 记住"这个站不支持续传"，下次不再白试。
 */
public final class Http {

	public static final String USER_AGENT = "J2ME-Loader-Plus/1.0 (Android)";

	private static final int BUFFER_SIZE = 16 * 1024;

	private Http() {}

	public static String resolve(String base, String path) {
		if (path == null || path.isEmpty()) {
			return null;
		}
		if (path.startsWith("http://") || path.startsWith("https://")) {
			return path;
		}
		if (base == null || base.isEmpty()) {
			return path;
		}
		final boolean baseSlash = base.endsWith("/");
		final boolean pathSlash = path.startsWith("/");
		if (baseSlash && pathSlash) {
			return base + path.substring(1);
		}
		if (!baseSlash && !pathSlash) {
			return base + '/' + path;
		}
		return base + path;
	}

	public static String getText(String url, int timeoutMs) throws IOException {
		HttpURLConnection conn = open(url, timeoutMs);
		try {
			final int code = conn.getResponseCode();
			if (code < 200 || code >= 300) {
				throw new IOException("HTTP " + code + " for " + url);
			}
			try (InputStream in = conn.getInputStream()) {
				byte[] data = readAll(in);
				return new String(data, parseCharset(conn.getContentType()));
			}
		} finally {
			conn.disconnect();
		}
	}

	public static DownloadResult download(File dst, String url, boolean allowResume,
										  int timeoutMs, ProgressListener listener)
			throws IOException {
		File dir = dst.getParentFile();
		if (dir != null && !dir.exists() && !dir.mkdirs()) {
			throw new IOException("Can't create dir: " + dir);
		}
		final long offset = (allowResume && dst.isFile()) ? dst.length() : 0;
		HttpURLConnection conn = open(url, timeoutMs);
		try {
			if (offset > 0) {
				conn.setRequestProperty("Range", "bytes=" + offset + "-");
			}
			final int code = conn.getResponseCode();
			final boolean resumed;
			if (code == 206 && offset > 0) {
				resumed = true;
			} else if (code >= 200 && code < 300) {
				// 服务端忽略了 Range，只能从头写，否则会拼出损坏文件
				resumed = false;
			} else {
				throw new IOException("HTTP " + code + " for " + url);
			}
			long total = contentLength(conn);
			if (resumed && total > 0) {
				total += offset;
			}
			long done = resumed ? offset : 0;
			try (InputStream in = conn.getInputStream();
				 OutputStream out = new FileOutputStream(dst, resumed)) {
				byte[] buf = new byte[BUFFER_SIZE];
				int len;
				while ((len = in.read(buf)) > 0) {
					out.write(buf, 0, len);
					done += len;
					if (listener != null) {
						listener.onProgress(done, total);
					}
				}
				out.flush();
			}
			return new DownloadResult(done, total, resumed, offset > 0 && !resumed);
		} finally {
			conn.disconnect();
		}
	}

	/** 兼容旧调用：一次性从 0 下载 */
	public static long download(String url, File dst, int timeoutMs, ProgressListener listener)
			throws IOException {
		return download(dst, url, false, timeoutMs, listener).bytes;
	}

	private static HttpURLConnection open(String url, int timeoutMs) throws IOException {
		HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
		conn.setInstanceFollowRedirects(true);
		conn.setConnectTimeout(timeoutMs);
		conn.setReadTimeout(timeoutMs);
		conn.setRequestProperty("User-Agent", USER_AGENT);
		conn.setRequestProperty("Accept", "*/*");
		return conn;
	}

	/** getContentLengthLong 是 API 24，这里手工解析以兼容 minSdk 21 */
	private static long contentLength(HttpURLConnection conn) {
		String value = conn.getHeaderField("Content-Length");
		if (value == null) {
			return -1;
		}
		try {
			return Long.parseLong(value.trim());
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static byte[] readAll(InputStream in) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream(8 * 1024);
		byte[] buf = new byte[BUFFER_SIZE];
		int len;
		while ((len = in.read(buf)) > 0) {
			out.write(buf, 0, len);
		}
		return out.toByteArray();
	}

	private static Charset parseCharset(String contentType) {
		if (contentType != null) {
			for (String part : contentType.split(";")) {
				String p = part.trim();
				if (p.toLowerCase().startsWith("charset=")) {
					String name = p.substring("charset=".length()).trim().replace("\"", "");
					try {
						return Charset.forName(name);
					} catch (Exception ignored) {
					}
				}
			}
		}
		return StandardCharsets.UTF_8;
	}

	public interface ProgressListener {
		void onProgress(long downloaded, long total);
	}

	public static final class DownloadResult {
		public final long bytes;
		public final long total;
		public final boolean resumed;
		public final boolean rangeIgnored;

		DownloadResult(long bytes, long total, boolean resumed, boolean rangeIgnored) {
			this.bytes = bytes;
			this.total = total;
			this.resumed = resumed;
			this.rangeIgnored = rangeIgnored;
		}
	}
}
