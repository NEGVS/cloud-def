package xCloud.controller.supabase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * @Description
 * @Author Andy Fan
 * @Date 2025/12/24 11:17
 * @ClassName UploadController
 */
@Tag(name = "UploadController", description = "UploadController")
@Slf4j
@RequestMapping("/genAI")
@RestController
public class UploadController {

    /** 上传目录前缀，后续换 bucket 目录结构只改这里 */
    private static final String UPLOAD_DIR = "products/";

    private final S3Client s3Client;

    public UploadController(S3Client s3Client) {
        this.s3Client = s3Client;
    }

    @Value("${supabase.bucket:images}") // Bucket 名称 如果不配置这些值，代码会使用注解中的默认值（images 和 <project-ref>）
    private String bucketName;

    @Value("${supabase.project-ref:<project-ref>}")
    private String projectRef;


    @Operation(summary = "上传文件到 Supabase Storage", description = "返回 bucket 公开访问 URL")
    @PostMapping("/api/upload")
    public ResponseEntity<Map<String, String>> uploadImage(@RequestParam("file") MultipartFile file) {
        // 空文件/缺参时 S3 侧会抛出难定位的 SDK 异常，入口直接挡掉
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(errorBody("上传失败: 文件为空"));
        }
        String key = null;
        try {
            // 生成唯一文件名；原名可能带路径分隔符或为空，只取最后一段并去掉空格、引号、反斜杠，避免拼出非法 object key
            String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
            originalName = originalName.substring(Math.max(originalName.lastIndexOf('/'), originalName.lastIndexOf('\\')) + 1).replaceAll("[\\s\"\\\\]", "_");
            key = UPLOAD_DIR + UUID.randomUUID() + "_" + (originalName.isEmpty() ? "file" : originalName);

            PutObjectRequest putRequest = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .contentType(file.getContentType() == null ? "application/octet-stream" : file.getContentType())
                    .build();

            log.info("上传文件 key={}, size={}, contentType={}", key, file.getSize(), file.getContentType());
            // 流式上传，避免 getBytes() 把整文件读进堆内存
            s3Client.putObject(putRequest, RequestBody.fromInputStream(file.getInputStream(), file.getSize()));

            // 生成 public URL（如果 bucket 是 public）
            String publicUrl = String.format("https://%s.supabase.co/storage/v1/object/public/%s/%s", projectRef, bucketName, key);
            log.info("上传成功 url={}", publicUrl);
            Map<String, String> response = new HashMap<>();
            response.put("url", publicUrl);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            // 网络、鉴权、bucket 不存在等问题都会走到这里，带上 key 方便定位
            log.error("上传文件失败 key={}", key, e);
            return ResponseEntity.internalServerError().body(errorBody("上传失败: " + e.getMessage()));
        }
    }

    /** 统一错误结构；用 HashMap 而非 Map.of，避免 e.getMessage() 为 null 时 NPE */
    private Map<String, String> errorBody(String message) {
        Map<String, String> body = new HashMap<>();
        body.put("error", message);
        return body;
    }
}
