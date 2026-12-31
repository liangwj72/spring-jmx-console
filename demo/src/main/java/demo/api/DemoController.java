package demo.api;

import java.util.concurrent.Callable;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * 健康检查控制器 提供应用程序健康状态检查接口
 */
@RestController
@Tag(name = "演示api", description = "演示api")
public class DemoController {

	public static final String DEMO_API = "/api/demo";

	@GetMapping(DEMO_API)
	@Operation(summary = "演示api", description = "演示api")
	@ApiResponse(responseCode = "200", description = "演示api")
	public ResponseEntity<DemoResponse> demo() {
		return ResponseEntity.ok(new DemoResponse("/api/demo"));
	}

	@GetMapping("/api/slow")
	@Operation(summary = "慢接口", description = "等待指定的毫秒数后返回，最长 10 秒")
	public DemoResponse slow(@RequestParam(defaultValue = "3000") long ms) throws InterruptedException {
		Thread.sleep(limit(ms));
		return new DemoResponse("/api/slow");
	}

	@GetMapping("/api/async")
	@Operation(summary = "异步接口", description = "在另一个线程中等待指定的毫秒数后返回，最长 10 秒")
	public Callable<DemoResponse> async(@RequestParam(defaultValue = "1000") long ms) {
		return () -> {
			Thread.sleep(limit(ms));
			return new DemoResponse("/api/async");
		};
	}

	@GetMapping("/api/error")
	@Operation(summary = "失败的接口", description = "总是抛出异常")
	public DemoResponse error() {
		throw new IllegalStateException("演示用的异常");
	}

	private static long limit(long ms) {
		return Math.max(0, Math.min(ms, 10_000));
	}

}