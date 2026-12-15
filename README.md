# RoomCare – Quản lý nhà trọ

RoomCare giúp chủ nhà quản lý phòng, hợp đồng và tiền thu hằng tháng. Người thuê có thể tra cứu hóa đơn, gửi biên lai và báo sự cố trên Android. Ứng dụng gọi API REST của Spring Boot để đọc và lưu dữ liệu trong MySQL.

## Giao diện RoomCare

| Chủ nhà | Người thuê | Quản trị viên |
| :---: | :---: | :---: |
| [<img src="docs/screenshots/landlord-dashboard.png" alt="Tình trạng phòng và biểu đồ doanh thu của chủ nhà" width="240">](docs/screenshots/landlord-dashboard.png) | [<img src="docs/screenshots/tenant-home.png" alt="Phòng đang thuê, các khoản cần thanh toán và thông báo" width="240">](docs/screenshots/tenant-home.png) | [<img src="docs/screenshots/admin-dashboard.png" alt="Thống kê nhà trọ, phòng và tăng trưởng tài khoản toàn hệ thống" width="240">](docs/screenshots/admin-dashboard.png) |

<details>
<summary>Xem thêm màn hình đăng nhập, khai báo khách và quản trị</summary>

| Đăng nhập | Khai báo khách ở qua đêm | Trung tâm quản trị |
| :---: | :---: | :---: |
| [<img src="docs/screenshots/login.png" alt="Đăng nhập RoomCare bằng email hoặc số điện thoại" width="240">](docs/screenshots/login.png) | [<img src="docs/screenshots/guest-stay.png" alt="Quét mã QR hoặc chọn ảnh hai mặt CCCD của khách lưu trú" width="240">](docs/screenshots/guest-stay.png) | [<img src="docs/screenshots/admin-hub.png" alt="Các mục quản lý tài khoản, chủ nhà, nhà trọ, báo cáo và thông báo" width="240">](docs/screenshots/admin-hub.png) |

</details>

## Tính năng theo vai trò

| Vai trò | Công việc chính |
| --- | --- |
| Chủ nhà (`LANDLORD`) | Quản lý nhà trọ, phòng, người thuê và hợp đồng. Duyệt yêu cầu đặt phòng, ghi chỉ số điện nước, lập hóa đơn, xác nhận thu tiền và nhắc nợ. Xử lý sự cố và khai báo lưu trú. |
| Người thuê (`TENANT`) | Tìm phòng, gửi yêu cầu đặt phòng, xem hợp đồng và yêu cầu gia hạn. Tra cứu công nợ, xem mã QR, gửi biên lai và xem lịch sử thanh toán. Báo sự cố và khai báo khách lưu trú. |
| Quản trị viên (`ADMIN`) | Xem thống kê, tra cứu chủ nhà và nhà trọ. Tạo, cập nhật, khóa hoặc mở khóa tài khoản. Xử lý báo cáo và gửi thông báo theo nhóm. |

## Công nghệ và yêu cầu

- [frontend/](frontend/) dùng Kotlin, XML và View Binding theo mô hình MVVM. Ứng dụng dùng Coroutines, StateFlow và gọi API qua Retrofit, OkHttp và Gson.
- [backend/](backend/) dùng [Spring Boot 3.2.0](backend/pom.xml), Spring Security, JWT và Spring Data JPA với Hibernate.
- [docs/](docs/) hướng dẫn cấu hình OTP và lưu trữ ảnh.

Cài JDK 17, Maven, MySQL 8.0 trở lên và Android Studio với Android SDK Platform 34. [Ứng dụng Android](frontend/app/build.gradle.kts) chạy từ API 24. Dự án có sẵn [Gradle Wrapper](frontend/gradle/wrapper/gradle-wrapper.properties).

## Chạy thử trên máy cá nhân

### 1. Chuẩn bị MySQL

Khởi động MySQL tại `localhost:3306`. Dùng cơ sở dữ liệu riêng cho môi trường phát triển vì [DataSeeder](backend/src/main/java/com/roomcare/backend/config/DataSeeder.java) có thể tạo và cập nhật dữ liệu mẫu mỗi khi backend chạy với profile `dev` mặc định.

```sql
CREATE DATABASE IF NOT EXISTS RoomCare CHARACTER SET utf8mb4;
```

Tài khoản MySQL cần quyền đọc, ghi dữ liệu và tạo, sửa bảng trong `RoomCare`. Theo [cấu hình mặc định](backend/src/main/resources/application.properties), Hibernate tự cập nhật bảng bằng `ddl-auto=update`. Với cơ sở dữ liệu mới, bạn có thể chuyển sang bước 2 ngay.

Nếu quản lý schema bằng SQL, [roomcare_full.sql](backend/database/roomcare_full.sql) tạo các bảng chính và để phần dữ liệu mẫu trong khối chú thích. [migration_uploaded_images.sql](backend/database/migration_uploaded_images.sql) bổ sung bảng thông tin ảnh. Với cơ sở dữ liệu cũ, hãy sao lưu và đối chiếu các tệp `migration_*.sql` trong [backend/database/](backend/database/) với schema hiện có.

> **Cảnh báo** — Script cũ `roomcare_phase2.sql` xóa cơ sở dữ liệu `RoomCare` trước khi tạo lại.

### 2. Tạo cấu hình cục bộ

Nếu chưa có `backend/.env`, sao chép [backend/.env.example](backend/.env.example) thành `backend/.env`. Điền thông tin của bạn theo dạng `TÊN_BIẾN=giá_trị`, mỗi dòng một biến. Mẫu chủ yếu dành cho OTP. **Bổ sung các biến MySQL và JWT** vào tệp này.

| Biến | Cách thiết lập |
| --- | --- |
| `DB_USERNAME`, `DB_PASSWORD` | Tài khoản và mật khẩu MySQL của bạn. |
| `JWT_SECRET` | Tự tạo khóa ký ngẫu nhiên, chẳng hạn 64 ký tự hex. Có thể đặt riêng `AUTH_TOKEN_PEPPER` để băm mã xác thực. |
| `ROOMCARE_IMAGE_DIR` | Tùy chọn. Mặc định ảnh được lưu tại `${user.home}/.roomcare/images`. Xem [cấu hình lưu ảnh](docs/IMAGE_UPLOAD.md). |

**Thử OTP cục bộ** — [Profile dev](backend/src/main/resources/application-dev.properties) mặc định bật `DEV_OTP_FALLBACK`. Trong `.env`, xóa giá trị mẫu sau dấu `=` của `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` và để trống thông tin xác thực Twilio. Khi đăng ký, xem mã ở dòng `[DEV-OTP]` trong log backend.

Để gửi OTP thật, điền các biến `MAIL_*` hoặc `TWILIO_*` theo hướng dẫn [Gmail SMTP](docs/GMAIL_AUTH_SETUP.md) hoặc [OTP qua email và SMS](docs/OTP_EMAIL_SMS_SETUP.md).

### 3. Chạy backend

Nếu muốn tự đặt mật khẩu quản trị viên mẫu, hãy đặt `ROOMCARE_DEV_ADMIN_PASSWORD` trong môi trường của terminal trước lần khởi động đầu tiên. Seeder đọc biến này trực tiếp bằng `System.getenv`.

Từ thư mục gốc, chạy các lệnh sau và giữ terminal mở. API mặc định chạy tại `http://localhost:8080`.

```sh
cd backend
mvn spring-boot:run
```

### 4. Chạy Android

1. Mở [frontend/](frontend/) trong Android Studio. Chọn JDK 17 cho Gradle và đồng bộ dự án.
2. Kiểm tra [Constants.kt](frontend/app/src/main/java/com/example/rental_property_management_app/utils/Constants.kt). [RetrofitClient](frontend/app/src/main/java/com/example/rental_property_management_app/network/RetrofitClient.kt) chọn URL theo thiết bị.
   - **Android Emulator** dùng `BASE_URL`. Địa chỉ `http://10.0.2.2:8080/` trỏ về máy chạy máy ảo.
   - **Điện thoại thật** cần kết nối được với máy chạy backend, chẳng hạn qua cùng mạng Wi-Fi. Đặt `DEVICE_BASE_URL` theo mẫu `http://<địa-chỉ-máy-chạy-backend>:8080/`. Khi dùng HTTP, cập nhật thẻ `domain` trong [network_security_config.xml](frontend/app/src/main/res/xml/network_security_config.xml) với cùng tên máy hoặc IP, bỏ giao thức và cổng.
3. Chọn module `app` và thiết bị, nhấn **Run**. Chạy lại từ Android Studio sau khi đổi URL.

**Lần đầu sử dụng** — Chỉ chủ nhà có thể tự đăng ký. Nhập cả Gmail và số điện thoại Việt Nam, chọn một kênh nhận OTP rồi đăng nhập bằng địa chỉ hoặc số đã xác thực. Thử thêm phòng vào nhà trọ mặc định. Chủ nhà có thể cấp tài khoản từ hồ sơ người thuê. Quản trị viên dùng tài khoản cấp nội bộ.

## API và kiểm thử

- Gọi `POST /api/auth/login` với hai trường JSON `emailOrPhone` và `password`. Dùng `data.accessToken` trong phản hồi để xác thực Bearer cho các API được bảo vệ, kể cả `GET /api/test/health`.
- Hai bộ Postman bao gồm [tài khoản, nhà trọ, phòng và người thuê](backend/RoomCare_Phase2_Postman.json) và [hồ sơ, thông báo, sự cố và cổng người thuê](backend/RoomCare_TV3_Postman.json). Đối chiếu yêu cầu với [ApiService.kt](frontend/app/src/main/java/com/example/rental_property_management_app/network/ApiService.kt) và [controller backend](backend/src/main/java/com/roomcare/backend/controller/).

| Thư mục | Lệnh |
| --- | --- |
| `backend/` | `mvn test` |
| `frontend/` trên Windows | `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` |
| `frontend/` trên macOS/Linux | `sh gradlew :app:testDebugUnitTest :app:assembleDebug` |

## Khắc phục lỗi kết nối

- **Backend không kết nối MySQL** — Kiểm tra dịch vụ MySQL, tên `RoomCare`, quyền tài khoản và vị trí `backend/.env`. Nếu máy chủ hoặc cổng khác mặc định, kiểm tra `spring.datasource.url`.
- **Android không kết nối được** — Kiểm tra backend đang chạy, IP hiện tại của máy tính, dấu `/` cuối URL và quyền truy cập cổng 8080 qua tường lửa. Nếu nhận `401`, kiểm tra phiên đăng nhập và JWT.

## Bảo mật và giới hạn

Không commit `.env`, khóa, mật khẩu, OTP hoặc ảnh cá nhân. [backend/.gitignore](backend/.gitignore) đã loại trừ `.env`. Chỉ dùng profile `dev` và HTTP để thử cục bộ. Khi triển khai, dùng HTTPS và tắt OTP giả lập.

[Mã tạo QR](backend/src/main/java/com/roomcare/backend/service/TenantPortalProviderImpl.java) dùng thông tin ngân hàng cố định. Không chuyển tiền thật khi chạy thử. Gửi biên lai không tự đánh dấu hóa đơn đã thanh toán. Chủ nhà xác nhận sau khi đối soát.

## Đóng góp

Khi gửi pull request, mô tả thay đổi, cách kiểm tra và ảnh hưởng đến API hoặc schema nếu có.
