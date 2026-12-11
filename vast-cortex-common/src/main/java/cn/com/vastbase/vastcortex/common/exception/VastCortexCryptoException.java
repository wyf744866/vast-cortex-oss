package cn.com.vastbase.vastcortex.common.exception;

/**
 * 落库凭证解密失败（密文非法或主密钥不一致），
 * 错误码 {@link VastCortexErrorCode#CRYPTO_DECRYPT_FAILED}（HTTP 500）。
 */
public class VastCortexCryptoException extends VastCortexException {

    public VastCortexCryptoException(String message) {
        super(VastCortexErrorCode.CRYPTO_DECRYPT_FAILED, message);
    }

    public VastCortexCryptoException(String message, Throwable cause) {
        super(VastCortexErrorCode.CRYPTO_DECRYPT_FAILED, message, cause);
    }
}
