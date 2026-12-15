---
title: 'Một nguồn, mười bản dựng'
---

##Phát triển bình thường

Chỉnh sửa lối chơi, thời gian kỹ năng, sát thương/configuration, mô hình, menu, hiệu ứng và nội dung trong `common/src/main/`. Thêm một lớp hoặc nội dung Java chung mới vào đó: tất cả mười bản dựng đều tự động nhận được nó. Phiên bản phát hành chuẩn chỉ có `gradle.properties` tại thư mục gốc của kho lưu trữ.

Chạy từ gốc:

```powershell
.\gradlew.bat releaseJars
```

Điều này tạo ra các bộ điều hợp phiên bản, chạy thử nghiệm và xây dựng Fabric/NeoForge 1.21.1, Fabric/Forge 1.20.1 Và Fabric/NeoForge 26.3. Cài đặt JDK 17, 21 và 25. Tiêu chí daemon đã đăng ký chọn Java 25 để chạy Gradle, ngay cả khi trình bao bọc bắt đầu từ Java 17 hoặc 21. Các mục tiêu trò chơi được biên dịch vẫn là Java 17 cho 1.20.1, Java 21 cho 1.21.1 và Java 25 cho 26.3. Thêm vào `--offline` khi các phần phụ thuộc được lưu vào bộ nhớ đệm. KHÔNG Minecraft instance được khởi chạy. KHÔNG JAR được xuất bản tới GitHub.

Nguồn của sự thật không phải là một bản sao được tạo ra. `build/shared/<profile>/src/main/` là đầu ra xây dựng dùng một lần. Không cam kết hoặc duy trì đầu ra đó. Các tệp chung trùng lặp cũ đã bị xóa khỏi mỗi cổng `src/main/`.

## Những gì vẫn dành riêng cho phiên bản

| Vị trí                                                                                                       | Trách nhiệm                                                                                    |
| ------------------------------------------------------------------------------------------------------------ | ---------------------------------------------------------------------------------------------- |
| `common/src/main/`                                                                                           | Lối chơi và kỹ năng thông thường/UI/VFX chỉnh sửa, một lần cho mỗi mục tiêu                    |
| `compat/profiles/fabric-1.20.1/`                                                                             | Java 17/1.20.1 API Và Fabric-bộ chuyển đổi cụ thể                                              |
| `compat/profiles/forge-1.20.1/`                                                                              | Java 17/1.20.1 API Và Forge-bộ chuyển đổi cụ thể                                               |
| `compat/profiles/mc-1.21.11/`                                                                                | Kết xuất, kiên trì và tải Java 21 API bộ điều hợp cho Minecraft 1.21.11                        |
| `compat/profiles/mc-26.3/`                                                                                   | Kết xuất gốc Java 25, mục/screen/input, đăng ký và thiệt hại API gã khổng lồ                   |
| `fabric/`, `neoforge/`, `fabric-1.20.1/src/main/`, `forge-1.20.1/src/main/`                                  | Đăng ký máy xúc/network điểm vào và siêu dữ liệu                                               |
| `ports/mc-1.21.11/common/src/main/`                                                                          | Tự nhiên 1.21.11 GPU, trạng thái kết xuất, hiệu ứng hậu kỳ và mixin API cầu                    |
| `ports/mc-26.3/common/src/main/`                                                                             | Cầu nối và mixin chỉ dành cho gốc không có chuẩn 1.21.1 đối tác                                |
| `ports/mc-1.21.11/fabric/`, `ports/mc-1.21.11/neoforge/`, `ports/mc-26.3/fabric/`, `ports/mc-26.3/neoforge/` | Vòng đời của trình tải gốc, sự kiện kết xuất, kết nối mạng, quy tắc truy cập và siêu dữ liệu   |
| Mỗi phiên bản `src/test/`                                                                                    | Thử nghiệm chống lại điều đó Minecraft API; các bài kiểm tra chung gốc vẫn là bộ hành vi chính |

Bộ điều hợp rõ ràng JSON trước/after đồ khốn. Bản dựng từ chối thiếu/ambiguous neo, loại trừ Java được chia sẻ hoặc nguồn chuẩn theo dõi tệp cục bộ. Họ không bao giờ âm thầm quay lại mã cổng cũ. Một lỗi đưa ra hồ sơ và tập tin cần chú ý. Những thay đổi hành vi phổ biến không nên được ghi lại dưới dạng khác biệt của bộ chuyển đổi.

Hầu hết các thay đổi thường lệ chỉ cần tệp chuẩn. A mới Minecraft API Thay đổi vòng đời của cuộc gọi hoặc kết xuất có thể yêu cầu chỉnh sửa bộ điều hợp nhỏ. Việc thêm một kỹ năng vẫn yêu cầu đăng ký bất kỳ tải trọng thực sự mới nào/entity/render gõ vào móc đăng ký hiện có của mỗi trình tải; không triển khai thuật toán kỹ năng riêng biệt cho mỗi phiên bản. A tải xuống duy nhất trên Minecraft các phiên bản là một lựa chọn đóng gói riêng biệt và không bắt buộc đối với bản dựng nguồn chia sẻ này.

Minecraft 26.3 kết xuất có hai hợp đồng gốc: Fabric thủ tục GPU tải lên/fences chạy vào `LevelRenderEvents.END_MAIN`, sau khi vanilla đóng lượt kết xuất chính của nó; NeoForge công dụng `AfterLevel`. Các lớp vật phẩm gốc vẫn áp dụng vanilla `-0.5` sự thay đổi nguồn gốc, do đó trình kết xuất chuẩn `+0.5` khoản bồi thường phải được giữ nguyên. Kiểm tra hồi quy gốc mô hình gốc thực hiện đường dẫn đỉnh được trích xuất hoàn chỉnh cho cả hai tay và chế độ xem khoảng không quảng cáo.

## Đang cập nhật một API bộ chuyển đổi

các 26.3 GPU công dụng cầu RenderPearlThứ tự vẽ được lập chỉ mục của: số lượng chỉ mục, số lượng phiên bản, chỉ mục đầu tiên, độ lệch đỉnh, phiên bản đầu tiên. Kiểm tra gửi lệnh của nó kiểm tra một bộ tứ được trích xuất thực sự thông qua `flush`; các bài kiểm tra chỉ hình học không thể phát hiện một khoảng trống GPU vẽ tranh.

Khi xung đột là có thật, hãy kiểm tra tên `compat/profiles/<profile>/<java-or-resources>/<path>.json`. Cập nhật nhỏ của nó `before`/`after` rất nhiều cho mã chuẩn hiện tại. Bảo toàn thuật toán chia sẻ và hạn chế sự khác biệt đối với API ranh giới.

Để chỉnh sửa bộ điều hợp lớn hơn, hãy tạo một tệp mong muốn được cập nhật tại đường dẫn được tạo, sau đó ghi lại rõ ràng một tệp đó (Python 3 là công cụ bảo trì tùy chọn, không cần thiết cho các bản dựng thông thường):

```powershell
python tools/capture-compat.py mc-26.3 java/net/godwand/skill/AtomicCrater.java
.\gradlew.bat releaseJars
```

Kiểm tra JSON diff trước khi chấp nhận nó. Không tạo lại mọi bộ chuyển đổi để che giấu xung đột trong trò chơi. `manifest.json` ghi lại các loại trừ tài nguyên gốc và di sản `recipe`/`advancement` đổi tên thư mục.

## Giới hạn xác minh

A xây dựng tổng hợp thành công chứng tỏ việc tạo, Java/API biên soạn, kiểm tra tự động và đóng gói cho 10 mục tiêu. Nó không chứng minh được sự bình đẳng về mặt hình ảnh trong các shaderpack, FPS, tất cả nội bộ của boss-mod hoặc hành vi nhiều người chơi. Fabric Và NeoForge 1.21.11 Và 26.1.2 được bao gồm.
