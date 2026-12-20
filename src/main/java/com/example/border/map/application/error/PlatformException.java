// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\error\PlatformException.java
package com.example.border.map.application.error;

import com.example.border.map.shared.error.ErrorCode;

/**
 * 携带对外错误码的应用异常。
 *
 * <p>领域层不认识 HTTP，但需要表达"这属于哪一类失败"，所以让它只携带
 * {@link ErrorCode}，由接口层的统一处理器翻译成状态码与响应体。</p>
 */
public class PlatformException extends RuntimeException {

    private final transient ErrorCode errorCode;

    /**
     * 构造。
     *
     * @param errorCode 对外错误码
     * @param message   面向人的说明
     */
    public PlatformException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    /**
     * 对外错误码。
     *
     * @return 错误码
     */
    public ErrorCode errorCode() {
        return errorCode;
    }
}
