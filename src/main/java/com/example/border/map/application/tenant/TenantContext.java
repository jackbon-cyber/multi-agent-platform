// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\tenant\TenantContext.java
package com.example.border.map.application.tenant;

import com.example.border.map.domain.shared.TenantId;

/**
 * 一次调用的租户上下文。
 *
 * <p>由服务端从凭证推导后写入，业务代码只读不写。刻意不提供 setter，
 * 避免任何一层（尤其是接口层）把客户端传来的租户值塞进来。</p>
 */
public final class TenantContext {

    private static final ThreadLocal<TenantId> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    /**
     * 写入当前线程的租户。仅供过滤器与测试使用。
     *
     * @param tenantId 租户
     */
    public static void set(TenantId tenantId) {
        CURRENT.set(tenantId);
    }

    /**
     * 读取当前租户。
     *
     * @return 租户；未设置时抛出异常而不是回退到默认租户
     */
    public static TenantId require() {
        TenantId tenantId = CURRENT.get();
        if (tenantId == null) {
            // 静默回退到默认租户会让"忘记设置"变成"跨租户读写"，必须响亮地失败。
            throw new IllegalStateException("tenant context is not set for the current request");
        }
        return tenantId;
    }

    /** 清理，防止线程复用时串租户。 */
    public static void clear() {
        CURRENT.remove();
    }
}
