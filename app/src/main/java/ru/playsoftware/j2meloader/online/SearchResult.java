package ru.playsoftware.j2meloader.online;

import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.List;

public class SearchResult {

	@SerializedName("total")
	public int total;

	@SerializedName("page")
	public int page;

	@SerializedName("pageSize")
	public int pageSize;

	@SerializedName("items")
	public List<OnlineGame> items;

	public static SearchResult empty(int page, int pageSize) {
		SearchResult r = new SearchResult();
		r.page = page;
		r.pageSize = pageSize;
		r.items = Collections.emptyList();
		return r;
	}

	public boolean hasMore() {
		if (items == null || items.isEmpty() || pageSize <= 0) {
			return false;
		}
		return page * pageSize < total;
	}
}
