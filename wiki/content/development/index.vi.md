---
title: 'Phát triển'
---

## Bố cục nguồn

- `common/`: chia sẻ Minecraft 1.21.1 lối chơi, mô hình, hiệu ứng và JUnit các bài kiểm tra.
- `fabric/`: Fabric 1.21.1 đăng ký và kết xuất/network móc.
- `neoforge/`: NeoForge 1.21.1 đăng ký và kết xuất/network móc.
- `fabric-1.20.1/`: Java độc lập 17 Fabric cổng và kiểm tra của nó.
- `forge-1.20.1/`: Java độc lập 17 Forge cổng và kiểm tra của nó.
- `ports/mc-26.3/`: riêng Java 25 Fabric/NeoForge xây dựng; xem của họ README/status. Fabric/NeoForge 1.21.11 sống ở `ports/mc-1.21.11/` và sử dụng cùng một nguồn chung kinh điển.
- `tools/`: chỉ phát triển tùy chọn QA. Nó không được đóng gói vào God Wand.

các 1.20.1 các dự án vẫn giữ các bản dựng Gradle riêng biệt vì Java của chúng/Minecraft/loader APIs khác nhau. Họ sử dụng các nguồn chung chuẩn mực thông qua các bộ điều hợp phiên bản nghiêm ngặt; không chỉnh sửa các triển khai đã sao chép. Xem [quyền sở hữu nguồn chia sẻ](/development/shared-sources). AtomicPortParityTest kiểm tra vũ đạo, hình học và nguồn đổ bóng phù hợp sau khi chuẩn hóa kẹp cần thiết API sự khác biệt.

## Yêu cầu xây dựng

Cài đặt JDK 17, 21 và 25. Lớp 9.8.2 và khung dệt 1.19.3 chạy tiếp JDK 25; đã đăng ký `gradle/gradle-daemon-jvm.properties` tập tin chọn nó tự động. A shell sử dụng Java 17 hoặc 21 vẫn có thể khởi chạy trình bao bọc. Các lọ mod kết quả tiếp tục nhắm mục tiêu Java 17/21/25 cho Minecraft 1.20.1 / 1.21.1 / 26.3 tương ứng. Forge 1.20.1 giữ lại Gradle của nó 8.8 xây dựng trên JDK 17.

Chạy `./gradlew -q javaToolchains` để kiểm tra phát hiện JDKs. Nếu được cài đặt JDK bị thiếu, hãy thêm đường dẫn tuyệt đối của nó vào đường dẫn của riêng bạn `~/.gradle/gradle.properties` (Cửa sổ: `%USERPROFILE%\.gradle\gradle.properties`), Ví dụ:

```properties
org.gradle.java.installations.paths=C:/Java/jdk-17,C:/Java/jdk-21,C:/Java/jdk-25
```

Sử dụng thư mục cài đặt thực tế của bạn. Giữ đường dẫn máy ra khỏi các tập tin kho lưu trữ. KHÔNG JDK dịch vụ tải xuống hoặc dịch vụ xây dựng trả phí là bắt buộc; mất tích JDKs phải được cài đặt cục bộ.

## Lệnh từ gốc

```powershell
.\gradlew.bat build                  # 1.21.1 common tests and both loaders
.\gradlew.bat :common:test          # shared JUnit suite
.\gradlew.bat buildFabric1201       # standalone Fabric 1.20.1
.\gradlew.bat buildForge1201        # standalone Forge 1.20.1
.\gradlew.bat build263              # standalone 26.3 Fabric and NeoForge
.\gradlew.bat build12111            # standalone 1.21.11 Fabric and NeoForge
.\gradlew.bat buildAll              # all ten builds and their checks
.\gradlew.bat releaseJars           # all ten builds plus build/release/*.jar
.\gradlew.bat :fabric:runClient     # ordinary manual Fabric 1.21.1 game
```

Trên Linux/macOS sử dụng `./gradlew`. Thêm vào `--offline` khi phụ thuộc/toolchains được lưu trữ. Các tác vụ cổng chuyển cài đặt đó tới các trình bao bọc con của chúng. Các tác vụ này chỉ bắt đầu quá trình xây dựng bảng điều khiển; họ không khởi động Minecraft.

Các phiên bản phát triển kết thúc bằng -dev thu thập các lọ đang được xây dựng/preview/<version>/ thay vì xây dựng/release/, vì vậy các bản xem trước vẫn tách biệt với các lọ đã phát hành.

Gốc `clean` xóa đầu ra xây dựng gốc. Mỗi bộ nạp/standalone build sở hữu thư mục build riêng. Sử dụng mười lọ được thu thập trong quá trình xây dựng/release thay vì các tập tin cũ được để ở nơi khác.

## QA phạm vi

Bộ phần mềm chung kiểm tra việc phục hồi địa hình/config an toàn, hình học mô hình/buffers, Thời gian nguyên tử, tính toán máy ảnh, giới hạn lưới và tính chẵn lẻ của cổng. Fabric 1.20.1 verifyAtomic Và Forge atomicSelfCheck chạy như một phần của quá trình kiểm tra của họ. Bản dựng và thử nghiệm mô phỏng không thiết lập lối chơi, FPS, shaderpack hoặc khả năng tương thích nhiều người chơi.

QA thăm dò trò chơi chỉ thay đổi thế giới thử nghiệm địa phương được đặt tên rõ ràng của chúng. Chạy bình thường runClient không có tập lệnh init để kiểm tra thủ công. Đừng bao giờ gắn một cuộc thăm dò vào thế giới cá nhân. Xây dựng/unit kiểm tra không cần điều khiển chuột hoặc bàn phím.
