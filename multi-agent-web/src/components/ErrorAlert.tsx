// d:\myproject\multi-agent-platform\multi-agent-web\src\components\ErrorAlert.tsx
import { Alert } from "antd";
import type { ApiError } from "../api/client";

/**
 * 统一错误展示。
 *
 * 三个字段都要显示：只有 message 无法定位代码路径，只有 code 无法排查，
 * 只有 requestId 才能把用户反馈对应到后端日志。
 */
export function ErrorAlert({ error }: { error: ApiError }) {
  return (
    <Alert
      type="error"
      showIcon
      message={`${error.code}: ${error.message}`}
      description={error.requestId ? `requestId: ${error.requestId}` : undefined}
      role="alert"
    />
  );
}
