package xCloud.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import xCloud.entity.ResultEntity;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * @Description 依赖健康检查：当前只做数据库连通性，独立于业务 controller，方便监控/排查直接调
 * @Author Andy Fan
 * @Date 2026-12-08
 * @ClassName HealthController
 */
@Tag(name = "HealthController", description = "服务依赖健康检查")
@Slf4j
@RestController
@RequestMapping("/health")
public class HealthController {

    /** 连接有效性校验超时，单位秒 */
    private static final int VALID_TIMEOUT_SECONDS = 2;

    @Resource
    private DataSource dataSource;

    /**
     * 测试数据库连接是否成功
     * <p>
     * 只拿到连接不代表可用：连接池里可能躺着已被 MySQL 服务端断开的死连接，
     * 所以额外真正执行一次 {@code SELECT 1}，结果才可信。
     *
     * @return connected 是否连通、database/version/url 连接信息、costMs 耗时
     */
    @Operation(summary = "测试数据库连接", description = "从连接池取一条连接执行 SELECT 1，返回连通性、数据库版本与耗时")
    @GetMapping("/db")
    public ResultEntity<Map<String, Object>> checkDatabase() {
        long start = System.currentTimeMillis();
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(VALID_TIMEOUT_SECONDS)) {
                log.warn("数据库连接不可用：isValid 校验超时 {}s", VALID_TIMEOUT_SECONDS);
                return ResultEntity.error("数据库连接不可用：连接校验超时");
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("SELECT 1");
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("connected", true);
            data.put("database", connection.getMetaData().getDatabaseProductName());
            data.put("version", connection.getMetaData().getDatabaseProductVersion());
            data.put("url", connection.getMetaData().getURL());
            data.put("costMs", System.currentTimeMillis() - start);
            log.info("数据库连接正常，耗时 {}ms", data.get("costMs"));
            return ResultEntity.success(data, "数据库连接正常");
        } catch (Exception e) {
            // 密码错误、网络不通、库不存在都会落到这里，必须打日志再返回，否则线上只剩一句失败信息
            log.error("数据库连接测试失败", e);
            return ResultEntity.error("数据库连接失败: " + e.getMessage());
        }
    }
}
