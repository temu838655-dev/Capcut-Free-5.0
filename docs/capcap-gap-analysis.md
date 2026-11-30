# Đối chiếu tính năng Capcut-Free-5.0 và CapCap

Ngày rà soát: 2026-11-28  
Nhánh rà soát: `main`  
Dự án tham chiếu: https://github.com/notepower2k1/CapCap

## Phạm vi và nguyên tắc

Capcut-Free-5.0 là ứng dụng Android độc lập. CapCap là ứng dụng desktop Windows dùng Python/PySide6. Chỉ đối chiếu năng lực và quy trình sản phẩm; không sao chép mã nguồn, tài nguyên, giao diện độc quyền hoặc giả định rằng thư viện desktop có thể chạy nguyên trạng trên Android.

Trạng thái trong tài liệu này dựa trên mã nguồn đã đọc. “Có trong giao diện” không đồng nghĩa đã được kiểm thử đầy đủ trên thiết bị thật.

## Hiện trạng đã xác minh trong Capcut-Free-5.0

- Phát video bằng Android VideoView/MediaController.
- Nhập và chỉnh sửa phụ đề; bộ phân tích SRT, WebVTT và một phần ASS.
- Nhập/xuất SRT, VTT, ASS; xem phụ đề đồng bộ theo vị trí phát.
- Timeline phụ đề cơ bản: thêm, sửa, xóa, kéo thời gian bắt đầu/kết thúc.
- Nhận dạng phụ đề cứng bằng OCR video qua VideoOcr; OCR ảnh bằng ML Kit Latin.
- Nhận dạng lời thoại qua OpenAI Whisper API; tệp âm thanh giới hạn 24 MB trong lớp Whisper.
- Dịch AI qua OpenAI/Gemini, chia lô 12 câu, giữ ngữ cảnh 3 cặp nguồn/bản dịch gần nhất; hỗ trợ nhiều khóa theo thứ tự, xoay vòng theo batch, fallback khác nhà cung cấp và giữ nguyên các câu chưa dịch khi batch thất bại.
- Dịch máy offline/thiết bị qua ML Kit sau khi tải mô hình.
- TTS OpenAI; TTS offline dựa trên giọng tiếng Việt đã cài trong Android TextToSpeech.
- Xuất WAV, tách âm thanh, thay/trộn track âm thanh vào MP4; có tùy chọn ghi phụ đề, độ phân giải, màu/cỡ/vị trí chữ, nền phụ đề và ducking.
- Xử lý tách âm thanh hàng loạt tối đa 30 video.
- Lưu dự án cục bộ bằng tên và xuất gói ZIP; metadata dự án có schema version, thời điểm lưu, số cue, URI video và nội dung phụ đề. Khi mở, ứng dụng phân tích lại phụ đề và xử lý trường hợp quyền đọc URI video đã hết hạn để không làm mất phụ đề.
- Giới hạn nội dung phụ đề cho mỗi dự án đặt tên là 1,5 MB UTF-8 do hiện vẫn dùng SharedPreferences; chưa có cơ sở dữ liệu, lịch sử phiên bản hay autosave theo checkpoint.
- Có ModelStore xác minh SHA-256 và dependency ONNX Runtime, nhưng chưa xác minh được một pipeline ASR/OCR/TTS neural offline hoàn chỉnh đang sử dụng các mô hình ONNX này.

## Việc vừa gia cố

- Bổ sung kiểm thử parser cho BOM/CRLF, cue nhiều dòng, thứ tự cue, WebVTT identifier/settings/NOTE, ASS text có dấu phẩy và mốc thời gian sai.
- Gia cố lưu/mở dự án: metadata có phiên bản, ngày lưu, số cue; kiểm tra lại dữ liệu khi mở; thông báo rõ nếu quyền truy cập video đã hết hạn và vẫn khôi phục phụ đề.
- Các thay đổi trên mới được ghi vào mã nguồn; chưa có kết quả chạy unit test, lint, build hoặc kiểm thử thiết bị trong lượt này.

## Gia cố đồng bộ thuyết minh (mã nguồn, chưa kiểm thử thiết bị)

- TTS phát theo thay đổi nội dung cue, không gọi lặp lại ở mỗi nhịp polling 150 ms.
- Chỉ bắt đầu cue mới khi TTS đang rảnh; nếu câu trước còn đọc, cue mới bị bỏ qua thay vì cắt ngang hoặc tạo hàng đợi lời thoại trễ.
- Khi tua video vượt ngưỡng phát hiện, tạm dừng, tắt thuyết minh hoặc đóng Activity, ứng dụng dừng TTS và xóa trạng thái utterance để tránh giữ trạng thái bận cũ.
- Trạng thái bận được giải phóng qua callback hoàn tất/lỗi của Android TextToSpeech; có đặt trạng thái bận ngay khi gửi yêu cầu để tránh race trước callback `onStart`.
- Giới hạn còn lại: đây là đồng bộ kiểu best-effort dựa trên `VideoView` và Android TTS, chưa phải time-stretch/phoneme alignment. Câu dài hơn khoảng hiển thị có thể bị bỏ qua hoặc kết thúc sau cue; cần kiểm thử trên nhiều TTS engine và video thực tế trước khi coi là đạt.

## Gia cố chất lượng xuất giọng WAV

- Kiểm tra danh sách cue, mốc bắt đầu/kết thúc, nội dung và PCM trước khi ghi WAV; từ chối dữ liệu rỗng hoặc sai định dạng.
- Khi âm thanh dài hơn thời lượng cue, thử tổng hợp lại với tốc độ tăng dần có giới hạn (tối đa 2.0x, tối đa 3 lần điều chỉnh) thay vì nội suy/ép mẫu làm thay đổi cao độ.
- Nếu câu vẫn không vừa thời lượng sau các lần thử, dừng xuất và báo người dùng kéo dài cue hoặc rút gọn lời thoại; không âm thầm xuất giọng méo.
- Bổ sung unit tests cho PCM hợp lệ, PCM lỗi, thử tăng tốc và trường hợp cue không thể vừa thời lượng.
- Chưa chạy unit tests/build hoặc kiểm tra chất lượng nghe trên thiết bị; các thay đổi mới chỉ được xác nhận đã ghi vào repository.

## Voice Studio: tốc độ đọc và căn thời lượng

- Bổ sung thanh chỉnh tốc độ đọc 0,75x–1,25x theo bước 0,025x; tốc độ được lưu trong tuỳ chọn ứng dụng, có màn hình điều chỉnh độc lập cho người dùng TTS offline và dùng cho nghe thử, đọc trực tiếp, xuất WAV AI, xuất WAV offline và luồng lồng tiếng tự động.
- Khi cue vượt thời lượng, engine thử tăng tốc tổng hợp theo tỷ lệ cần thiết, tối đa 2,0x và tối đa 3 lần thử bổ sung.
- Không còn nội suy co ngắn PCM để ép vừa cue vì thao tác đó làm thay đổi cao độ. Nếu vẫn không vừa, quá trình xuất báo lỗi để người dùng kéo dài cue hoặc rút gọn lời thoại.
- Bổ sung kiểm thử logic cho tốc độ cơ sở, retry tăng tốc, PCM lỗi và cue không thể căn vừa.
- Chưa xác nhận build/unit test và chưa nghe thử trên thiết bị Android; tính tương thích tốc độ tối đa của từng engine TTS vẫn cần kiểm thử thực tế.

## So sánh năng lực

| Năng lực | CapCap | Capcut-Free-5.0 hiện tại | Khoảng cách |
|---|---|---|---|
| Nhận diện giọng nói | Faster-Whisper, SenseVoice, CPU/GPU | Whisper API | Cần ASR offline thực sự |
| OCR phụ đề | RapidOCR/ONNX | ML Kit, VideoOcr | Cần kiểm tra độ chính xác, tracking và hiệu năng |
| Dịch AI | Gemini, OpenAI, DeepSeek, Ollama, Google/Bing | Gemini, OpenAI, ML Kit | Thiếu provider, quản lý nhiều khóa và fallback sâu |
| Ngữ cảnh hội thoại | Phân tích nhân vật, quy tắc xưng hô hai chiều, rolling context | Prompt dịch theo lô, ngữ cảnh 3 câu | Thiếu phân tích nhân vật và bộ nhớ ngữ cảnh xuyên lô |
| TTS | Piper, Edge, CapCut, ElevenLabs, VieNeu | OpenAI và Android TTS offline | Thiếu engine offline đóng gói, diarization và gán giọng theo nhân vật |
| Tách giọng/nhạc | Vocal/BGM separation | Chưa thấy pipeline tách nguồn | Thiếu tách Vocals/BGM độc lập |
| Chỉnh sửa timeline | Nhiều track/layer: subtitle, blur, logo, mask, text | Timeline phụ đề cơ bản | Thiếu track/layer đa loại và thao tác chuyên nghiệp |
| Preview | libmpv, frame-accurate | VideoView | Cần preview chính xác và điều khiển seek/timeline tốt hơn |
| Chế độ video dọc/ngang | Workspace thích ứng 16:9/9:16 | Chưa thấy workspace thích ứng | Cần thiết kế riêng cho điện thoại |
| Hàng đợi | Quality/Performance, worker riêng, tiếp tục/xuất riêng | Tách âm thanh hàng loạt | Thiếu queue xử lý dự án bền vững |
| Xuất video | FFmpeg, NVENC/CPU fallback, audio stems, CapCut Draft | Media3/custom mux pipeline | Cần kiểm chứng codec, phụ đề, audio sync và xuất ổn định |
| Quản lý dự án | Project workflow đầy đủ | Lưu tên + video URI + SRT trong SharedPreferences | Cần lưu metadata, track, cấu hình, asset và phục hồi URI |

## Ưu tiên triển khai

### P0 — Độ tin cậy và an toàn dữ liệu

1. Tách xử lý nền khỏi Activity; dùng lifecycle-aware worker, tiến trình, hủy tác vụ và phục hồi sau khi app bị đóng.
2. Lưu project dạng thư mục/manifest có phiên bản; sao chép hoặc quản lý quyền truy cập URI bền vững cho mọi asset.
3. Không ghi đè phụ đề nếu project/video đã đổi; lưu checkpoint sau từng giai đoạn.
4. Sửa pipeline TTS đồng bộ: không cắt câu đang đọc khi chuyển cue; xử lý khoảng lặng, câu chồng thời gian, seek/pause và tốc độ giọng.
5. Bổ sung kiểm tra đầu ra: thời lượng audio/video, sample rate, codec, timestamp, subtitle bounds và lỗi mux.

### P1 — Dịch thuật chất lượng cao

1. Quản lý danh sách API key theo thứ tự; xoay vòng tuần tự khi quota/rate limit hoặc lỗi key; không chuyển sang dịch máy trước khi thử hết key/provider được cấu hình.
2. Phân loại lỗi 400/401/403/404/429/5xx; không retry vô hạn lỗi cấu hình hoặc prompt.
3. Lưu kết quả từng batch nguyên tử; resume từ batch thành công cuối cùng, không dịch lại hoặc mất câu.
4. Thêm bước phân tích nhân vật, quan hệ, giới tính khi có bằng chứng, quy tắc xưng hô hai chiều và rolling context ledger.
5. Có màn hình duyệt/sửa quy tắc nhân vật trước khi dịch; giữ nguyên số câu, thứ tự và timestamp.

### P2 — Media engine và biên tập

1. Đánh giá Media3 Transformer cho export; chỉ dùng FFmpeg/NDK nếu có dependency và giấy phép phù hợp.
2. Xây timeline nhiều track: video, subtitle, voice, BGM, text, logo, blur/mask.
3. Tách Vocals/BGM bằng mô hình on-device có kiểm tra dung lượng RAM, nhiệt độ và khả năng tăng tốc.
4. Preview 16:9/9:16 thích ứng; seek chính xác, waveform và thumbnail tải nền.
5. Xuất riêng voice/BGM/mix và preset độ phân giải, FPS, bitrate; bảo toàn audio gốc khi lồng tiếng.

### P3 — Trải nghiệm hoàn chỉnh

1. Giao diện mobile-first: chọn video → nhận diện → dịch → lồng tiếng → chỉnh sửa → xuất.
2. Hàng đợi nhiều dự án, trạng thái tiến trình, pause/resume/cancel và thông báo nền.
3. Preset theo thể loại/ngôn ngữ, subtitle style, voice profile và template dự án.
4. Kiểm tra khả năng tương thích thiết bị, quyền truy cập tệp, codec và giới hạn tài nguyên.

## Điều kiện phát hành

Không tuyên bố tương đương CapCap chỉ vì các nút chức năng đã xuất hiện. Mỗi hạng mục phải có kiểm thử logic, kiểm thử thiết bị Android thật, video dài, video dọc, audio nhiều kênh, mất mạng, hết quota, thiếu dung lượng, app bị đóng giữa chừng và khôi phục dự án. Bản preview không được gắn nhãn production release cho đến khi các kiểm tra bắt buộc đạt.

## Tài liệu tham chiếu

- CapCap README: https://github.com/notepower2k1/CapCap/blob/main/README.md
- CapCap technical stack: https://github.com/notepower2k1/CapCap/blob/main/docs/technical-stack.md
- CapCap project structure: https://github.com/notepower2k1/CapCap/blob/main/docs/project-structure.md
- CapCap how-to-use: https://github.com/notepower2k1/CapCap/blob/main/docs/how-to-use.md


## Cập nhật sau đợt hoàn thiện AI translation

- API key có thể nhập nhiều dòng hoặc phân tách bằng dấu phẩy/chấm phẩy; khóa được xử lý trong bộ nhớ, không lưu vào dự án.
- Mỗi batch thử lần lượt các khóa của provider chính; lỗi giới hạn tốc độ/lỗi máy chủ được retry có giới hạn rồi chuyển khóa tiếp theo.
- Khi toàn bộ khóa chính không khả dụng, ứng dụng thử danh sách khóa của provider dự phòng nếu người dùng đã cấu hình.
- Nếu batch thất bại sau khi đã dịch một phần, ứng dụng giữ lại các câu đã dịch và giữ nguyên văn bản nguồn của các câu còn lại, đồng thời lưu bản nháp để tránh mất nội dung.
- Đã bổ sung unit tests cho phân tích danh sách khóa, kiểm tra tên model và bảo toàn timestamp/nội dung trong kết quả dịch dở dang.

**Chưa xác nhận:** chưa có kết quả build/lint/unit test/Android Emulator smoke test được kiểm tra trong phiên này. Những thay đổi trên chưa đủ điều kiện để tuyên bố production release.


## Cập nhật Voice Studio — phân vai nhiều nhân vật

- Bổ sung mô hình hồ sơ giọng đọc theo dự án: ID nhân vật, tên hiển thị và cấu hình giọng/giọng vùng.
- Gán giọng theo từng cue bằng fingerprint SHA-256 từ thời gian bắt đầu, thời gian kết thúc và nội dung. Việc sắp xếp lại danh sách cue không làm lệch phân vai; khi nội dung hoặc timestamp của một cue thay đổi, cue đó cần được rà soát và gán lại.
- Metadata phân vai được lưu cùng dự án có tên và trong bản nháp ứng dụng; SRT/VTT/ASS vẫn giữ nguyên định dạng, không chèn thẻ riêng làm hỏng khả năng tương thích.
- Bộ kết xuất WAV và luồng tự động lồng tiếng AI xuất MP4 có đường xử lý chọn voice riêng cho từng cue, giữ nguyên kiểm tra PCM và giới hạn tăng tốc đã có.
- Gói ZIP dự án kèm `voice-profiles.properties`; đã bổ sung luồng nhập ZIP trong ứng dụng, kiểm tra cấu trúc và giới hạn kích thước, phục hồi video, SRT và hồ sơ phân vai. Video được sao chép vào vùng lưu trữ riêng của ứng dụng để không phụ thuộc quyền URI của tệp ZIP gốc.
- Bổ sung unit tests cho lưu/đọc hồ sơ, phân vai, fallback về giọng mặc định, xóa hồ sơ và chọn đúng voice cho từng cue.

**Giới hạn hiện tại:** giao diện phân vai đang ở mức gán thủ công từng cue; chưa có diarization tự động, chưa tự suy luận danh tính nhân vật từ nội dung, chưa áp dụng hồ sơ nhiều giọng cho Android offline TTS. Những phần này cần triển khai riêng và kiểm thử thực tế.

**Trạng thái xác minh:** commit `04756c3` cho giao diện quản lý hồ sơ đã vượt build/lint/unit tests và Android Emulator smoke test. Các commit mở rộng phân vai sang AI MP4 và ZIP import/restore đang được GitHub Actions kiểm tra; chỉ xác nhận đạt khi workflow mới nhất hoàn tất.


## Cập nhật Voice Studio — giọng Android offline theo từng nhân vật

- Tách cấu hình giọng AI (provider voice/accent) khỏi ID giọng Android TextToSpeech; hai loại cấu hình không ghi đè lẫn nhau.
- Hồ sơ nhân vật có thể lưu ID một giọng Việt offline đã cài trên thiết bị. Bộ chọn chỉ liệt kê giọng tiếng Việt không yêu cầu mạng và không mang feature `notInstalled`.
- Khi xuất WAV/MP4 offline, renderer đổi giọng Android TTS theo từng cue; hồ sơ không gán giọng riêng sẽ dùng giọng offline mặc định đã chọn trong ứng dụng.
- Nếu một ID giọng đã lưu không còn khả dụng (ví dụ người dùng đổi engine hoặc gỡ dữ liệu giọng), quá trình xuất dừng và báo chọn lại; không âm thầm thay giọng nhân vật.
- Nâng metadata phân vai lên version 2; bộ đọc vẫn chấp nhận version 1 và coi giọng offline của các hồ sơ cũ là chưa đặt, giữ tương thích với dự án cũ và ZIP cũ.
- Bổ sung unit tests cho lưu/đọc giọng offline, tách biệt với giọng AI, tương thích metadata version 1 và kiểm tra ID không hợp lệ.

**Giới hạn cần xác minh:** danh sách giọng phụ thuộc engine và gói dữ liệu tiếng Việt trên từng máy. CI/Emulator không thể chứng minh thiết bị người dùng có đủ giọng; cần thử trên ít nhất hai engine/thiết bị Android thực tế trước khi tuyên bố chất lượng giọng hoặc khả năng tương thích rộng.


## Cập nhật 2026-12-01 — gia cố media, bảo vệ tệp và tối ưu APK

- Tách phép tính timeline audio/video thành `MediaTimeline`, dùng chung mốc thời gian microsecond; giữ khoảng lệch khi track âm thanh bắt đầu trước/sau video và giới hạn cả hai track tại thời điểm kết thúc video.
- Bổ sung unit tests cho timeline: audio bắt đầu trước video, audio bắt đầu sau video, timestamp/duration không hợp lệ, tràn số và sample nằm trước origin.
- Gia cố cleanup đầu ra cho VideoMux, MixExport, ProjectBundle và AiVoice: chỉ xóa URI đích nếu output stream đã mở thành công và thao tác ghi thực sự bắt đầu; tránh xóa nhầm đích chưa được chạm tới khi preflight/synthesis thất bại.
- Bật ABI split cho ARMv7, ARM64, x86 và x86_64; CI cài bản x86_64 lên emulator. Artifact debug được đo ở lượt CI 2026-12-01 có kích thước: ARM64 74,334,084 bytes; ARMv7 54,737,948 bytes; x86 82,718,512 bytes; x86_64 84,536,080 bytes. Đây là APK debug theo kiến trúc, không phải bản release ký production.
- Workflow CI hiện hủy các lượt Android CI cũ khi có commit mới, tránh tiếp tục chạy các pipeline lỗi thời.

**Xác minh CI:** các lượt 46522203083, 46522208099, 46522213006, 46522435766, 46522558509 và 46522677362 đều hoàn thành Build, Lint, Unit Test và Emulator Smoke Test thành công. Một số lượt ABI đầu tiên thất bại riêng ở bước tải artifact do tên artifact giữa job build/smoke chưa đồng nhất; tên đã được chuẩn hóa và lượt 46522435766 cùng lượt mới nhất 46522677362 đã vượt qua toàn bộ workflow.

**Chưa đủ điều kiện production:** smoke test hiện chỉ cài và khởi chạy app, kiểm tra bốn tab và khởi động lại Activity; nó chưa thực hiện xuất video/audio thực tế trên điện thoại Android thật. Repository cũng chưa có cấu hình ký release bằng keystore production ổn định. Không phát hành APK debug như bản chính thức.
