package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.llm.entity.ConfigRevision;
import cn.com.vastbase.vastcortex.llm.mapper.ConfigRevisionMapper;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;

@Service
public class ConfigRevisionServiceImpl implements ConfigRevisionService {

    private static final int SINGLETON_ID = 1;

    private final ConfigRevisionMapper mapper;

    public ConfigRevisionServiceImpl(ConfigRevisionMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public long current() {
        ConfigRevision row = mapper.selectById(SINGLETON_ID);
        return row == null || row.getRevision() == null ? 0L : row.getRevision();
    }

    @Override
    public void increment() {
        mapper.update(null, Wrappers.<ConfigRevision>lambdaUpdate()
                .setSql("revision = revision + 1")
                .eq(ConfigRevision::getId, SINGLETON_ID));
    }

    @Override
    public void incrementFromProbe() {
        increment();
    }
}
