// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\shared\PageResult.java
package com.example.border.map.domain.shared;

import java.util.List;

/**
 * 一页结果。
 *
 * <p>游标是不透明字符串：调用方只负责原样回传，不解析它。
 * 这样换存储实现（内存 → JDBC）时游标编码可以自由变化，而不破坏 API 契约。</p>
 *
 * @param items      本页条目
 * @param nextCursor 下一页游标；没有更多数据时为 null
 * @param <T>        条目类型
 */
public record PageResult<T>(List<T> items, String nextCursor) {

    /**
     * 校验并构造。
     */
    public PageResult {
        items = List.copyOf(items);
    }

    /**
     * 是否还有下一页。
     *
     * @return 存在下一页游标时返回 true
     */
    public boolean hasMore() {
        return nextCursor != null;
    }
}
