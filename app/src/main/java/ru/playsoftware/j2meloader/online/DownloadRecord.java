package ru.playsoftware.j2meloader.online;

/** 下载队列里的一条记录，可直接被 Gson 序列化做持久化 */
public class DownloadRecord {

	public String id = "";
	public String title = "";
	public String url = "";
	public String path = "";

	public long done;
	/** -1 表示服务端没给 Content-Length，进度不可知 */
	public long total = -1;

	/** 0 排队 1 下载中 2 完成 3 失败 4 取消 */
	public int state = DownloadCenter.STATE_QUEUED;

	public String error;
	public int attempts;
	public long updatedAt;

	public int percent() {
		if (total <= 0) {
			return -1;
		}
		return (int) Math.min(100, done * 100 / total);
	}

	public boolean isActive() {
		return state == DownloadCenter.STATE_QUEUED || state == DownloadCenter.STATE_RUNNING;
	}

	@Override
	public String toString() {
		return "DownloadRecord{" + id + ", " + title + ", state=" + state
				+ ", " + done + "/" + total + '}';
	}
}
