# Ảnh RoomCare

## Cấu hình

Triển khai backend trước khi cập nhật ứng dụng Android. Với `spring.jpa.hibernate.ddl-auto=update` như trong dự án, Hibernate tạo bảng `uploaded_images` khi khởi động. Nếu quản lý schema bằng SQL, chọn đúng cơ sở dữ liệu RoomCare rồi chạy [migration_uploaded_images.sql](../backend/database/migration_uploaded_images.sql) trước khi khởi động. Không cần sửa các cột URL hiện tại.

Đặt `ROOMCARE_IMAGE_DIR` trong môi trường chạy Spring Boot hoặc trong `backend/.env` để đổi thư mục lưu ảnh. Mặc định là `${user.home}/.roomcare/images` của tài khoản chạy Java. Tài khoản này cần quyền đọc, ghi và xóa tệp tại đây. Dùng thư mục riêng bên ngoài mã nguồn và thư mục web tĩnh. Đặt trên ổ đĩa bền vững, gắn cùng thư mục cho mọi instance backend và sao lưu cùng cơ sở dữ liệu. Chỉ metadata được lưu trong MySQL.

Dùng HTTPS cho môi trường triển khai. Địa chỉ HTTP trong cấu hình Android hiện tại phục vụ phát triển cục bộ. Nếu có reverse proxy, cho phép yêu cầu multipart tới 9 MiB và chuyển tiếp header `Authorization`. Không xuất bản trực tiếp thư mục ảnh.

## Giao tiếp với API

`POST /api/images?purpose=ROOM` nhận `multipart/form-data` với một phần tên `file` và JWT trong `Authorization: Bearer …`. Backend kiểm tra và giải mã nội dung JPEG/PNG, tối đa 8 MiB, 20 triệu điểm ảnh, mỗi cạnh tối đa 8192 px. Ảnh được mã hóa lại để bỏ siêu dữ liệu và lưu bằng UUID. Android tự xử lý chiều xoay của ảnh trước khi tải.

Ví dụ phản hồi thành công

```json
{
  "success": true,
  "message": "Success",
  "data": { "url": "/api/images/3f52b94d-35f2-40e1-8505-6d1a273aad35" }
}
```

Gửi nguyên `data.url` vào trường tương ứng của API nghiệp vụ sau khi tất cả ảnh tải thành công. Backend kiểm tra người tải và mục đích trong giao dịch lưu bản ghi.

| Mục đích | Người tải | API nhận ảnh | Trường |
| --- | --- | --- | --- |
| `ROOM` | Chủ nhà | `POST /api/landlord/rooms`, `PUT /api/landlord/rooms/{id}` | `imageUrl` |
| `INCIDENT` | Người thuê | `POST /api/tenant/incidents`, `PUT /api/tenant/incidents/{id}` | `imageUrl` |
| `PAYMENT_PROOF` | Người thuê | `POST /api/tenant/invoices/{id}/payment-proof` | Gửi `proofUrl`, đọc `paymentProofUrl` |
| `GUEST_FRONT`, `GUEST_BACK` | Người thuê | `POST /api/tenant/guest-stays` | `frontImageUrl`, `backImageUrl` |

Khi cập nhật, bỏ trường hoặc gửi `null` để giữ ảnh cũ. Gửi chuỗi rỗng để gỡ ảnh. Khi gỡ biên lai, vẫn cần nội dung chuyển khoản theo quy tắc gửi minh chứng. Hóa đơn chờ chủ nhà xác nhận thực thu.

`GET /api/images/{id}` dùng JWT và trả dữ liệu ảnh với `Cache-Control: no-store`. Chỉ ảnh đã gắn với bản ghi mới xem được. Người thuê đã đăng nhập trên marketplace và chủ nhà quản lý phòng xem được ảnh phòng. Ảnh riêng tư yêu cầu tài khoản người thuê hoặc chủ nhà liên quan đến bản ghi. Người thuê không xem được ảnh minh chứng của hóa đơn nháp hoặc đã hủy. Thiếu xác thực trả 401. Ảnh không có hoặc ngoài phạm vi xem trả 404.

Ứng dụng đọc URL HTTP/HTTPS cũ bằng kết nối riêng, không gửi JWT cho máy chủ ngoài. Quyền truy cập của những URL này vẫn do nơi lưu cũ quản lý. Dữ liệu `content://` hoặc `file://` cũ chỉ trỏ tới thiết bị gốc. Muốn dùng lại cần chọn và tải lại ảnh từ thiết bị còn giữ tệp. `documentUrl` của hợp đồng không thay đổi.

## Thử lại và dọn tệp

Ứng dụng giữ ảnh đã tải thành công trong phiên chỉnh sửa để thử lại khi mất mạng hoặc khi lưu biểu mẫu thất bại. Nếu một mặt CCCD lỗi, chỉ mặt còn thiếu cần tải lại. Có thể thay ảnh hoặc bỏ ảnh trước khi gửi.

Sau 5 phút khởi động và mỗi giờ sau đó, backend xét tối đa 100 ảnh tải lên quá 24 giờ không còn tham chiếu. Tác vụ khóa từng hàng và kiểm tra lại cả năm trường trước khi xóa. Ảnh đã gắn với bất kỳ bản ghi nào được giữ lại. Nếu bản nháp để quá lâu và tệp tạm đã được dọn, chọn lại ảnh.

## Kiểm tra

- Chạy `mvn test` từ `backend`. `ImageUploadTest` dùng tệp tạm, Spring Security, MockMvc và repository giả lập.
- Chạy `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` từ `frontend`. `PhotoUploadTest` kiểm tra quy tắc giữ, thay, gỡ ảnh, thứ tự gửi, lỗi mạng, thử lại và multipart.
- Trên máy Windows dùng JDK 17 với mã hóa hệ thống Cp1252, nếu Gradle báo `ClassNotFoundException` cho các lớp kiểm thử trong đường dẫn chứa chữ `ó`, lệnh đã kiểm tra trong PowerShell là `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest "-Pkotlin.incremental=false" "-Dorg.gradle.jvmargs=-Xmx2048m -Dfile.encoding=windows-1252"`. Tùy chọn chỉ áp dụng cho lần chạy đó.
- Khi có thiết bị hoặc máy ảo, chạy `.\gradlew.bat :app:connectedDebugAndroidTest`. `PhotoPickerInstrumentedTest` dùng URI từ FileProvider để kiểm tra kết quả chọn, đọc qua ContentResolver, giải mã preview và đóng gói multipart.
- Trên thiết bị, kiểm tra lại sau khi đăng nhập bằng tài khoản người thuê, chủ nhà liên quan và một tài khoản khác. Thử gửi sự cố chỉ có mô tả, gửi biên lai khi mất mạng, thay ảnh phòng, gỡ ảnh và kiểm tra độc lập từng mặt CCCD.
