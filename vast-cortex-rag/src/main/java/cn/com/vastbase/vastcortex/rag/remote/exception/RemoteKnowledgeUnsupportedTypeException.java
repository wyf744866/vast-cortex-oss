package cn.com.vastbase.vastcortex.rag.remote.exception;

import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;

/**
 * 库内出现未注册适配器的类型（脏数据）时，运行期探活 / 检索显式失败。
 */
public class RemoteKnowledgeUnsupportedTypeException extends VastCortexException {

    public RemoteKnowledgeUnsupportedTypeException(String type) {
        super(VastCortexErrorCode.BAD_REQUEST, "unsupported remote knowledge type: " + type);
    }
}
