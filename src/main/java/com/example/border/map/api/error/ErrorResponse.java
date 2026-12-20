// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\error\ErrorResponse.java
package com.example.border.map.api.error;

import com.example.border.map.shared.error.ErrorCode;

/**
 * 统一错误信封。
 *
 * <p>所有失败响应都是这一个形状，客户端只需要写一次解析逻辑。
 * {@code requestId} 与响应头里的请求标识一致，便于把用户反馈对应到日志。</p>
 *
 * @param code      错误码
 * @param message   面向人的说明，不含内部细节
 * @param requestId 请求关联标识
 */
public record ErrorResponse(String code, String message, String requestId) {

    /**
     * 从错误码构造。
     *
     * @param errorCode 错误码
     * @param message   说明
     * @param requestId 请求标识
     * @return 错误信封
     */
    public static ErrorResponse of(ErrorCode errorCode, String message, String requestId) {
        return new ErrorResponse(errorCode.name(), message, requestId);
    }
}
