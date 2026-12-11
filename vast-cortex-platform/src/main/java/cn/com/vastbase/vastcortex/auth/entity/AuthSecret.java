package cn.com.vastbase.vastcortex.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 密钥行（vc_auth_secret）：JWT 签名密钥等按固定 id 存放的机密值。
 */
@TableName("vc_auth_secret")
public class AuthSecret {

    @TableId(type = IdType.INPUT)
    private String id;

    private String secretValue;

    public AuthSecret() {
    }

    public AuthSecret(String id, String secretValue) {
        this.id = id;
        this.secretValue = secretValue;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getSecretValue() {
        return secretValue;
    }

    public void setSecretValue(String secretValue) {
        this.secretValue = secretValue;
    }
}
