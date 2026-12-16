---
title: 'Khả năng tương thích sát thương của Boss — 1.3.3'
---

Đường sát thương chung áp dụng cho tất cả mười mục tiêu được hỗ trợ, bao gồm Fabric/NeoForge 1.21.11, 26.1.2 Và 26.3. Fuga sử dụng cùng một đường dẫn. Thử nghiệm lối chơi Boss-mod của Fuga vẫn đang chờ xử lý.

## Thay đổi

Singularity, Earth Drill, Supernova, Stone Cannon và Atomic sử dụng cùng một lộ trình sát thương phép thuật phía máy chủ cho các mục tiêu sống không phải của người chơi. Spatial Path không có giai đoạn hư hỏng và không thay đổi. Thiệt hại được định cấu hình, tỷ lệ cấp độ sạc, hệ số nhân toàn cầu và thời gian tấn công hiện có vẫn được giữ nguyên; sát thương bằng không không kích hoạt lệnh gọi lại khi đánh trúng trùm.

Loại sát thương bỏ qua giáp, kháng/enchantment các cổng giảm thiểu và bất khả xâm phạm được sử dụng bởi nhiều ông chủ đã được sửa đổi. Nó không bỏ qua thời gian hồi chiêu của đòn đánh vanilla. Mục tiêu của người chơi giữ nguyên nguồn sát thương và đường bảo vệ ban đầu. Không có thao tác xóa thực thể chung hoặc ghi đè tình trạng bắt buộc nào được thêm vào.

CataclysmMã bị tổn thương của ông chủ được ghi lại bằng văn bản nếu không sẽ hạn chế thiệt hại và từ chối hoặc làm suy yếu các cuộc tấn công từ xa. Con đường vượt qua bất khả xâm phạm của nó chấp nhận nguồn này; sự tái sinh tùy chọn/hurt-time thẻ được bao gồm. Đây là những tích hợp dựa trên thẻ, không bắt buộc Cataclysm sự phụ thuộc. Vòng nổ chính và vòng áp suất nguyên tử đều sử dụng đường dẫn sát thương chung.

Sát thương của Ender Dragon xuyên qua phần đầu của nó API. Atomic chỉ ghi lại mục tiêu sau khi lệnh gọi sát thương của nó thành công, cho phép thử lại một đòn bị từ chối trong khi cột vẫn chạm tới mục tiêu đó.

Desert Behemoths' Các phân đoạn sâu là các lớp con Thực thể chứ không phải LivingEntity. Các giai đoạn gây sát thương theo khu vực giờ đây cũng tìm thấy các bộ phận này, giải quyết bộ điều khiển và tránh làm hỏng cùng một con sâu nhiều lần thông qua các bộ phận khác nhau trong một lần đánh vào một khu vực. tùy chọn công khai blastHit(int) và di sản blastHit() APIs bảo toàn sự rút lui của mod/drop logic mà không yêu cầu JAR lúc khởi động. TRONG Sandworm 1.1.1, cái API đếm vụ nổ thay vì tiêu thụ thông thường HP: một phép thuật gây sát thương 9999 không có nghĩa là 9999 điểm có thể bị trừ khỏi bộ đếm đó và nó dễ bị tổn thương/retreat các giai đoạn vẫn nằm trong tầm kiểm soát.

## Bằng chứng và giới hạn

- Kiểm tra phần đã cài đặt Cataclysm 1.21.1-3.33 JAR và xuất bản Cataclysm nguồn sếp.
- Đã kiểm tra đã lắp đặt Sandworm 1.1.1 phương pháp công khai và bộ điều khiển được xuất bản/segment nguồn.
- Kiểm tra bao gồm thiệt hại được cấu hình/attacker ghi công, bỏ qua thẻ, bảo toàn nguồn người chơi, lượt truy cập nguyên tử bị từ chối, định tuyến phần rồng, cả sâu tùy chọn APIs, loại bỏ sâu trùng lặp trên mỗi khu vực, bằng không/invalid hư hỏng và đóng gói đăng ký/tag sự ngang bằng.
- Đã tải về tác giả-xuất bản Wither Storm 1.20.1-4.2.1 thẩm quyền giải quyết JAR chỉ để phân tích. Cả phương pháp gây tổn thương thực thể và phân đoạn chính của nó đều chuyển tiếp sát thương bất khả xâm phạm vượt qua đến đường dẫn sát thương siêu lớp thông thường trước cổng pha thông thường của chúng. Đã xác nhận tên thẻ bị xáo trộn so với tên thẻ cục bộ 1.20.1 ánh xạ. Loại phép thuật mới cung cấp thẻ đó. Chủ sở hữu đã bị xóa JAR phiên bản không xác định và không có thực Wither Storm lối chơi/regeneration thử nghiệm đã được chạy; đây không phải là lời hứa sẽ tiêu diệt ngay lập tức mọi giai đoạn hoặc hệ thống y tế tư nhân.
- Việc kiểm tra bản dựng và đơn vị không thiết lập khả năng tương thích lối chơi thực sự. Yêu cầu chủ sở hữu phải kiểm tra các phiên bản mod trùm cụ thể trước khi xác nhận các kết hợp đó được xác minh.

Các nguồn được kiểm tra: https://github.com/lender544/new1.20.1 , https://github.com/frozenhamburgers/desert-behemoths-sandworms và quan chức https://modrinth.com/mod/crackers-wither-storm-mod 4.2.1 giải phóng. Nguồn của bên thứ ba đã được sử dụng cho API chỉ phân tích; không có triển khai của bên thứ ba nào được gói trong God Wand.
