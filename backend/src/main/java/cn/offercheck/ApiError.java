package cn.offercheck;

import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

class ApiError extends RuntimeException {
    final int status;

    ApiError(int status, String message) {
        super(message);
        this.status = status;
    }

    static ApiError bad(String message) { return new ApiError(400, message); }
    static ApiError missing() { return new ApiError(404, "记录不存在或已被移除"); }
    static ApiError conflict() { return new ApiError(409, "记录已变更，请刷新后再试"); }
    static ApiError denied() { return new ApiError(403, "当前身份没有此权限"); }

    static String field(String value, String label, int max, boolean required) {
        String v = value == null ? "" : value.strip();
        if (required && v.isBlank()) throw bad("请填写" + label);
        if (v.length() > max) throw bad(label + "不能超过 " + max + " 个字符");
        if (v.indexOf(0) >= 0) throw bad(label + "含有无效字符");
        return v;
    }
}

@RestControllerAdvice
class ErrorHandler {
    @ExceptionHandler(ApiError.class)
    ResponseEntity<?> onApiError(ApiError error) {
        return ResponseEntity.status(error.status).body(Map.of("message", error.getMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> badFormat() {
        return ResponseEntity.badRequest().body(Map.of("message", "输入格式有误，请检查后重试"));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> duplicate() {
        return ResponseEntity.status(409).body(Map.of("message", "这条记录已存在，请刷新后重试"));
    }
}
