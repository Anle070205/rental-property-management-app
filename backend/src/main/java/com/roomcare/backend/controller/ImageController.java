package com.roomcare.backend.controller;

import com.roomcare.backend.dto.ApiResponse;
import com.roomcare.backend.entity.UploadedImage.Purpose;
import com.roomcare.backend.entity.User;
import com.roomcare.backend.service.ImageService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.io.IOException;

@RestController
@RequestMapping("/api/images")
@RequiredArgsConstructor
public class ImageController {
    private final ImageService images;

    public record UploadResponse(String url) {}

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<UploadResponse> upload(@AuthenticationPrincipal User user,
                                              @RequestParam Purpose purpose,
                                              @RequestPart("file") MultipartFile file) throws IOException {
        return ApiResponse.success(new UploadResponse(images.upload(user, purpose, file)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal User user, @PathVariable String id) {
        return images.download(user, id)
                .map(image -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .contentType(MediaType.parseMediaType(image.contentType()))
                        .header("X-Content-Type-Options", "nosniff")
                        .body(image.file()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> forbidden(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalidPurpose() {
        return ResponseEntity.badRequest().body(ApiResponse.error("Vui lòng chọn đúng loại ảnh"));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiResponse<Void>> missingFile() {
        return ResponseEntity.badRequest().body(ApiResponse.error("Vui lòng chọn ảnh"));
    }
}
