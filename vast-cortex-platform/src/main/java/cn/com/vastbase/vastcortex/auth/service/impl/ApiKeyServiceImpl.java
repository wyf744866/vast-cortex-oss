package cn.com.vastbase.vastcortex.auth.service.impl;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.mapper.ApiKeyRecordMapper;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.common.utils.IdUtils;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;

/**
 * {@link ApiKeyService} 默认实现。
 */
@Service
public class ApiKeyServiceImpl implements ApiKeyService {

    private final ApiKeyRecordMapper mapper;
    private final SecureRandom secureRandom = new SecureRandom();

    public ApiKeyServiceImpl(ApiKeyRecordMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<ApiKeyRecord> list() {
        // 投影排除 key_plain：列表/矩阵路径不把明文拉进内存（旧 findAll 同语义）
        return mapper.selectList(Wrappers.<ApiKeyRecord>lambdaQuery()
                .select(ApiKeyRecord::getId, ApiKeyRecord::getName,
                        ApiKeyRecord::getKeyPrefix, ApiKeyRecord::getCreatedAt)
                .orderByDesc(ApiKeyRecord::getCreatedAt));
    }

    @Override
    public boolean existsByName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        return mapper.selectCount(Wrappers.<ApiKeyRecord>lambdaQuery()
                .eq(ApiKeyRecord::getName, name.trim())) > 0;
    }

    @Override
    public CreatedApiKey create(String name) {
        if (name == null || name.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.BAD_REQUEST, "name is required");
        }
        String trimmed = name.trim();
        if (existsByName(trimmed)) {
            throw new VastCortexException(VastCortexErrorCode.BAD_REQUEST, "api key project name already exists");
        }
        byte[] random = new byte[AuthConstants.API_KEY_RANDOM_BYTES];
        secureRandom.nextBytes(random);
        String plain = AuthConstants.API_KEY_PLAIN_PREFIX + HexFormat.of().formatHex(random);
        String prefix = plain.substring(0, Math.min(AuthConstants.API_KEY_PREFIX_DISPLAY_CHARS, plain.length()));
        String id = IdUtils.newId();
        ApiKeyRecord row = new ApiKeyRecord();
        row.setId(id);
        row.setName(trimmed);
        row.setKeyPrefix(prefix);
        row.setKeyPlain(plain);
        mapper.insert(row);
        return new CreatedApiKey(id, trimmed, prefix, plain);
    }

    @Override
    public void delete(String id) {
        if (id == null || id.isBlank()) {
            throw new VastCortexNotFoundException("api key not found");
        }
        boolean deleted = mapper.deleteById(id.trim()) > 0;
        if (!deleted) {
            throw new VastCortexNotFoundException("api key not found");
        }
    }

    @Override
    public String findNameById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        ApiKeyRecord row = mapper.selectOne(Wrappers.<ApiKeyRecord>lambdaQuery()
                .select(ApiKeyRecord::getName)
                .eq(ApiKeyRecord::getId, id.trim()));
        if (row == null || row.getName() == null || row.getName().isBlank()) {
            return null;
        }
        return row.getName().trim();
    }

    @Override
    public CreatedApiKey get(String id) {
        if (id == null || id.isBlank()) {
            throw new VastCortexNotFoundException("api key not found");
        }
        ApiKeyRecord row = mapper.selectById(id.trim());
        if (row == null) {
            throw new VastCortexNotFoundException("api key not found");
        }
        String plain = row.getKeyPlain();
        if (plain == null || plain.isBlank()) {
            throw new VastCortexNotFoundException("api key not found");
        }
        return new CreatedApiKey(row.getId(), row.getName(), row.getKeyPrefix(), plain);
    }

    @Override
    public ApiKeyRecord requireValid(String presentedPlainKey) {
        if (presentedPlainKey == null || presentedPlainKey.isBlank()) {
            throw new VastCortexException(VastCortexErrorCode.API_KEY_UNAUTHORIZED);
        }
        // 鉴权路径同样投影排除 key_plain：eq 条件已用明文比对，无须再把明文查回内存
        List<ApiKeyRecord> found = mapper.selectList(Wrappers.<ApiKeyRecord>lambdaQuery()
                .select(ApiKeyRecord::getId, ApiKeyRecord::getName,
                        ApiKeyRecord::getKeyPrefix, ApiKeyRecord::getCreatedAt)
                .eq(ApiKeyRecord::getKeyPlain, presentedPlainKey.trim()));
        if (found.isEmpty()) {
            throw new VastCortexException(VastCortexErrorCode.API_KEY_UNAUTHORIZED);
        }
        return found.get(0);
    }
}
