# Publisher–Subscriber với RabbitMQ (Java)

Dự án mô phỏng hệ thống **thông báo đăng ký môn học** theo mẫu kiến trúc **Publisher–Subscriber** sử dụng **Java 21**, **RabbitMQ**, **Gson** và **SQLite**.

Khi sinh viên đăng ký môn, chương trình **Đăng ký** (`RegisterPublisher`) chỉ phát một sự kiện JSON gồm mã sinh viên (`studentId`), mã môn (`courseId`), số tín chỉ (`credits`) và mã sự kiện duy nhất (`eventId`) lên Exchange `fanout` của RabbitMQ. Các chương trình độc lập quan tâm sẽ tự nhận và xử lý theo nghiệp vụ riêng:

- **`RegisterPublisher`** _(Publisher)_: phát thông báo đăng ký mới và lưu sự kiện vào SQLite để hỗ trợ gửi lại thông báo cũ (`resend`).
- **`EmailSubscriber`** _(Subscriber)_: lắng nghe queue `enrollments.email` và in thông báo xác nhận gửi email.
- **`TuitionSubscriber`** _(Subscriber)_: lắng nghe queue `enrollments.tuition`, tính học phí và lưu `eventId` vào SQLite để chống cộng trùng.
- **`ScheduleSubscriber`** _(Subscriber)_: lắng nghe queue `enrollments.schedule`, lưu và in danh sách môn đã đăng ký của sinh viên.
- **`StatisticsSubscriber`** _(Subscriber)_: lắng nghe queue `enrollments.statistics` và thống kê sĩ số sinh viên khác nhau đăng ký từng môn.
- **`Enrollment` & `PubSub`**: lớp mô hình sự kiện (JSON) và lớp tiện ích dùng chung (kết nối RabbitMQ, mở SQLite, khai báo Exchange/Queue).

## Yêu cầu & Cách chạy nhanh

- **Yêu cầu:** Java 21+, Maven 3.8+, Docker Compose.
- **Khởi động RabbitMQ & đóng gói dự án:**

```bash
docker compose up -d --wait
mvn clean package
```

- **Chạy các Subscriber ở các cửa sổ terminal riêng** _(trên Windows CMD, chạy `chcp 65001` để hiển thị tiếng Việt có dấu)_:

```bash
java -Dstdout.encoding=UTF-8 -cp target/rabbitmq-pubsub-1.0.0.jar com.pubsub.EmailSubscriber
java -Dstdout.encoding=UTF-8 -cp target/rabbitmq-pubsub-1.0.0.jar com.pubsub.TuitionSubscriber
java -Dstdout.encoding=UTF-8 -cp target/rabbitmq-pubsub-1.0.0.jar com.pubsub.ScheduleSubscriber
java -Dstdout.encoding=UTF-8 -cp target/rabbitmq-pubsub-1.0.0.jar com.pubsub.StatisticsSubscriber
```

- **Gửi sự kiện đăng ký hoặc gửi lại sự kiện cũ:**

```bash
java -Dstdout.encoding=UTF-8 -cp target/rabbitmq-pubsub-1.0.0.jar com.pubsub.RegisterPublisher register SV01 KTPM 3
java -Dstdout.encoding=UTF-8 -cp target/rabbitmq-pubsub-1.0.0.jar com.pubsub.RegisterPublisher resend "<eventId>"
```

- Giao diện quản trị RabbitMQ Management: `http://localhost:15672` (`guest` / `guest`).

---

## Trả lời 5 câu hỏi & minh chứng

### Câu 1: Đăng ký 1 môn — Email, Học phí, Thời khóa biểu có đều nhận được thông báo không?

- Có, cả 3 chương trình Email, Học phí và Thời khóa biểu đều nhận được cùng một thông báo đăng ký (cùng `eventId`) và xử lý độc lập theo nhiệm vụ riêng (Email in thông báo xác nhận gửi cho sinh viên, Học phí cộng thêm tiền, Thời khóa biểu thêm môn vào danh sách môn). Khi đăng ký, sự kiện sẽ được đẩy lên Exchange fanout, còn mỗi Subscriber có một queue riêng gắn vào Exchange đó nên RabbitMQ sao chép thông báo tới tất cả các queue.

![Hình 1.1](images/hinh-1-1.png)

_Hình 1.1. Kết quả đăng ký 1 môn (SV01 / KTPM / 3 tín chỉ): cửa sổ trên trái là Publisher (Đăng ký), 3 cửa sổ còn lại là các Subscriber (Học phí, Thời khóa biểu, Email) đều nhận được cùng sự kiện._

![Hình 1.2](images/hinh-1-2.png)

_Hình 1.2. Giao diện RabbitMQ Management cho thấy Exchange `enrollments` đang bind với 3 queue riêng biệt: `enrollments.email`, `enrollments.schedule` và `enrollments.tuition`._

---

### Câu 2: Nếu cả 3 chương trình cùng đọc một hàng đợi thì chuyện gì xảy ra? Vì sao?

- Khi cả 3 chương trình đều cùng lắng nghe một hàng đợi duy nhất và giả sử ta gửi 3 sự kiện đăng ký thì mỗi thông báo chỉ được giao cho 1 trong 3 chương trình chứ không phải cả 3 đều nhận. Vì trong RabbitMQ, khi nhiều consumer cùng đọc một queue, broker chỉ giao mỗi message cho một consumer, lần lượt theo kiểu vòng tròn (round-robin), nên 2 chương trình còn lại không nhận được message đó. Ngay khi consumer đó xử lý xong và gửi `ack`, message bị xóa khỏi hàng đợi.

![Hình 2.1](images/hinh-2-1.png)

_Hình 2.1. Kết quả khi cả 3 Subscriber cùng đọc chung 1 hàng đợi: Publisher gửi 3 môn (MH01, MH02, MH03) nhưng mỗi Subscriber chỉ nhận đúng 1 môn theo cơ chế chia vòng tròn (Email nhận MH01, Thời khóa biểu nhận MH02, Học phí nhận MH03)._

---

### Câu 3: Tắt Học phí, đăng ký 5 môn rồi bật lại — Học phí có nhận đủ 5 không? Nếu mất thì sửa thế nào?

- Học phí vẫn nhận đủ cả 5 thông báo ngay khi bật lại. Nếu bị mất thì nguyên nhân thường là do dùng queue tạm thời (`exclusive = true` hoặc `autoDelete = true` khiến tắt subscriber là xóa luôn queue), queue chưa từng được bind trước đó, hoặc không lưu bền vững khi RabbitMQ restart. Cách khắc phục (đã cấu hình trong chương trình): khai báo Exchange & Queue bền vững (`durable = true`, `exclusive = false`, `autoDelete = false`) và bind sẵn; gửi message persistent và dùng ack thủ công (`autoAck = false`, chỉ gọi `basicAck` sau khi xử lý xong).

![Hình 3.1](images/hinh-3-1.png)

_Hình 3.1. Trạng thái hàng đợi `enrollments.tuition` trên RabbitMQ Management khi tắt Học phí và gửi 5 môn: cả 5 thông báo vẫn được lưu chờ trong queue (`Ready = 5`)._

![Hình 3.2](images/hinh-3-2.png)

_Hình 3.2. Sau khi bật lại `TuitionSubscriber` (cửa sổ dưới trái), chương trình lập tức nhận và xử lý đủ cả 5 môn của SV03 với tổng học phí 5.000.000 đ._

---

### Câu 4: Muốn thêm chương trình Thống kê sĩ số từng môn, có phải sửa chương trình Đăng ký không?

- Không phải sửa chương trình Đăng ký. Ta chỉ cần viết thêm chương trình Thống kê, tạo một Queue riêng rồi bind vào Exchange fanout đang có. Khi Đăng ký phát sự kiện như bình thường, RabbitMQ tự động sao chép thông báo sang để Thống kê cập nhật mà không phải chỉnh sửa bất kỳ dòng nào ở Đăng ký.

![Hình 4.1](images/hinh-4-1.png)

_Hình 4.1. Thêm mới `StatisticsSubscriber` (cửa sổ phải) và chạy lại `RegisterPublisher` cũ (cửa sổ trái) cho 2 sinh viên SV04A, SV04B cùng đăng ký môn CNPM: Thống kê tự động nhận sự kiện và cập nhật sĩ số CNPM từ 1 SV lên 2 SV._

---

### Câu 5: Một thông báo bị gửi 2 lần — học phí có bị cộng 2 lần không? Sửa thế nào?

- Không bị cộng 2 lần vì chương trình Học phí đã được cài cơ chế chống trùng. Tuy nhiên, nếu không xử lý chống trùng thì học phí sẽ bị cộng 2 lần do trong Pub/Sub 1 thông báo có thể bị gửi lặp lại.
- Cách sửa: Thiết kế Subscriber có tính idempotent (nhận trùng nhiều lần vẫn chỉ cho đúng 1 kết quả). Cụ thể, mỗi thông báo được gắn một mã sự kiện duy nhất (`eventId`), và chương trình Học phí lưu các mã đã xử lý xuống cơ sở dữ liệu (dùng làm khóa chính để chống trùng). Khi nhận được thông báo, chương trình kiểm tra xem `eventId` đã tồn tại hay chưa — nếu đã có thì bỏ qua, không cộng tiền nữa. Nhờ lưu bền vững xuống CSDL, kể cả khi tắt rồi bật lại chương trình và gửi lại thông báo cũ, Học phí vẫn phát hiện được sự kiện trùng.

![Hình 5.1](images/hinh-5-1.png)

_Hình 5.1. Thử nghiệm gửi trùng sự kiện của SV06 (cùng mã sự kiện): cửa sổ trái chạy `register` rồi `resend`; cửa sổ phải (Học phí) cộng 1.500.000 đ ở lần register đầu tiên, sau khi tắt bật lại và nhận sự kiện lần 2 đã báo "Bỏ qua sự kiện trùng" và giữ nguyên tổng học phí._
