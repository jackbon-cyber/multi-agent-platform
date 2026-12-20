// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\capability\CapabilityController.java
package com.example.border.map.api.capability;

import com.example.border.map.application.capability.CapabilityCatalog;
import com.example.border.map.application.error.PlatformException;
import com.example.border.map.shared.error.ErrorCode;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 可选能力查询端点。
 *
 * <p>未启用的能力返回 501 而不是 500 或空响应：调用方需要区分
 * "这个部署没有该能力"和"该能力出错了"，前者重试无用，后者值得重试。</p>
 */
@RestController
@RequestMapping("/api/v1/capabilities")
public class CapabilityController {

    private final CapabilityCatalog capabilityCatalog;

    public CapabilityController(CapabilityCatalog capabilityCatalog) {
        this.capabilityCatalog = capabilityCatalog;
    }

    /**
     * 列出已启用能力。
     *
     * @return 能力标识列表
     */
    @GetMapping
    public CapabilityListResponse list() {
        return new CapabilityListResponse(capabilityCatalog.enabledCapabilityIds());
    }

    /**
     * 查询单个能力是否启用。
     *
     * @param capabilityId 能力标识
     * @return 状态
     */
    @GetMapping("/{capabilityId}")
    public CapabilityStatusResponse status(@PathVariable String capabilityId) {
        boolean enabled = capabilityCatalog.isEnabled(capabilityId);
        if (!enabled) {
            throw new PlatformException(ErrorCode.CAPABILITY_NOT_ENABLED,
                    "capability not enabled in this deployment: " + capabilityId);
        }
        return new CapabilityStatusResponse(capabilityId, true);
    }

    /**
     * 能力列表。
     *
     * @param enabled 已启用的能力标识
     */
    public record CapabilityListResponse(List<String> enabled) {
    }

    /**
     * 单个能力状态。
     *
     * @param capabilityId 能力标识
     * @param enabled      是否启用
     */
    public record CapabilityStatusResponse(String capabilityId, boolean enabled) {
    }
}
