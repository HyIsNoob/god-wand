---
title: 'God Wand máy chủ chuyên dụng'
---

Cài đặt phù hợp Minecraft/loader God Wand JAR trên cả máy chủ và mọi máy khách. Fabric máy chủ và máy khách cũng cần Fabric API. Cài đặt đồ họa máy khách và gói đổ bóng bên ngoài vẫn ở trên máy khách. Không cài đặt nhiều bộ tải/version JARs cùng nhau. Cập nhật cả máy chủ và máy khách lên 1.3.3 cùng nhau: thời gian hồi chiêu của mỗi kỹ năng sử dụng thông báo từ máy chủ đến máy khách mới.

God Wand cài đặt máy chủ nằm trong cấu hình/godwand-server.json; tùy chọn máy khách nằm trong cấu hình/godwand-client.json và K màn hình. Khởi động lại thế giới/server sau khi thay đổi cấu hình máy chủ.

## QA vào ngày 27-10-2026

Fabric/NeoForge 1.21.1 Và Fabric/Forge 1.20.1 mỗi máy khởi động một máy chủ chuyên dụng từ nguồn phát triển tích hợp, được tải God Wand 1.3.0, tạo ra một sự cô lập QA thế giới, đạt đến Xong, trả lời RCON lệnh liệt kê, chạy các dấu tích bổ sung và lưu/stopped sạch sẽ. Không có trình chặn tải lớp chỉ dành cho máy khách nào xảy ra. Nhật ký: xây dựng/dedicated-qa/<flavor>/launch.log và kiểm tra.log. Máy chủ thử nghiệm bị hạn chế lặp lại và bị dừng.

các QA tập lệnh init là công cụ/dedicated-qa.gradle. Điểm dừng địa phương/check người trợ giúp là công cụ/dedicated_qa_stop.py. Đây là những công cụ phát triển, không được phát hành JARs. Forge máy chủ QA bỏ qua downloadAssets bởi vì máy chủ không cần kết cấu máy khách/audio. đầu tiên NeoForge run cần tải xuống phụ thuộc Netty phía máy chủ trước khi khởi động ngoại tuyến.

Điều này xác minh khởi động chuyên dụng/ticking/shutdown trong môi trường phát triển. Sự tham gia của khách hàng thực tế, các phiên bản Atomic đồng thời, phát hành JAR quá trình sản xuất bootstrap và khả năng tương thích với các mod máy chủ khác vẫn cần thử nghiệm nhiều người chơi.

## Sửa tiêu điểm nguyên tử

Trạng thái bỏ qua hiện nằm trong phạm vi diễn viên đang hoạt động và được đặt lại bởi địa phương tiếp theo CHARGE gói. Mất tiêu điểm hoặc mở màn hình sẽ tạm dừng máy quay phim thay vì đặt dấu thời gian trong tương lai để chặn các lần truyền sau đó. Đóng màn hình sẽ tiếp tục quay camera nếu diễn viên vẫn hoạt động. Esc/F5 vẫn chỉ bỏ qua rạp chiếu phim hiện tại. A hồi quy bao gồm mất tiêu điểm, màn hình tạm dừng, tiếp tục và truyền mới ngay lập tức sau khi bỏ qua.

Trên máy chủ chuyên dụng, Alt-Tab không tạm dừng thời gian của máy chủ: quá trình truyền có thể tiến triển hoặc hoàn thành khi máy khách đi vắng.

## So sánh camera và khí xung quanh

So sánh giống nhau JAR ôn tập, K các tùy chọn (đặc biệt là Post Shaders và Dynamic FOV), FOV, hiển thị khoảng cách và địa hình được tải. Khí xung quanh thể tích nguyên tử cần tùy chọn Post Shaders của mod, nhưng không yêu cầu nguồn bên ngoài. Iris/Oculus shaderpack. Khoảng cách camera bị hạn chế bởi khoảng cách hiển thị hiệu quả, tính sẵn có của đoạn và sự cản trở của địa hình. Các bài kiểm tra tính chẵn lẻ của nguồn bao gồm các tài nguyên máy ảnh, vũ đạo, hình học và đổ bóng được chia sẻ; đầu ra giống hệt pixel trên các bộ tải/shaderpacks chưa được thành lập.
