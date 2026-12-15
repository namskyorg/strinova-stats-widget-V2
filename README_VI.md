# STRINOVA Stats Widget Public v2.3.3

Bản public **Widget-Only**. APK cài thành phần Android App Widget, không đăng ký màn hình ứng dụng hoặc biểu tượng MAIN/LAUNCHER. Người dùng thêm widget từ danh sách Widgets của launcher và thao tác trực tiếp trên widget.

## Tính năng

- Mỗi thiết bị nhập UID Strinova của người dùng đó; không hard-code UID cá nhân trong source.
- Menu UID và bộ chọn chỉ số mở thành cửa sổ nổi nội bộ khi chạm nút/ô trên widget. Không có app drawer shortcut.
- Tên người chơi, level, thứ hạng và rank badge lấy theo UID từ Statnova.
- Ảnh nhân vật được phát hiện từ hero artwork trên trang hồ sơ Statnova; có công cụ căn chỉnh vị trí/kích thước bằng thao tác chạm và kéo trong cửa sổ chỉnh ảnh.
- Ảnh nền mặc định và ảnh nền do người dùng chọn được lưu cục bộ trên thiết bị.
- Tự chọn layout lớn/compact theo kích thước launcher cấp cho widget.
- Bốn ô chỉ số có thể chạm riêng để mở danh sách chọn. Chọn một chỉ số đã được gán ở ô khác sẽ hoán đổi vị trí, tránh hai ô trùng nhau.
- Danh mục 45 chỉ số gồm Career/Season Ranked, Fights, Skills & Objective, Best Game Records và Stored Matches. Hai phạm vi Season Career và các trận đã lưu được tách riêng; có thêm Season Wins và Head Hits % (tự tính từ API).
- Career lấy từ `GET /api/players/{uid}`. Thống kê trận đã lưu lấy từ `GET /api/players/{uid}/summary`. Summary được cache riêng; nếu endpoint summary tạm lỗi, widget vẫn hiển thị profile mới và giữ summary cũ.
- Các công thức định dạng chính bám theo Statnova: Win Rate làm tròn phần trăm; K/D và KDA hai chữ số thập phân (mẫu số deaths tối thiểu là 1); Kills/Game và Assists/Game một chữ số; ADR làm tròn số nguyên; HS Kills = Head Kills / Kills; MVP Rate = MVPs / Games.
- Skill Damage/Game ưu tiên giá trị Statnova đã render trên trang hồ sơ; nếu không có sẽ dùng phép tính dự phòng từ career data.
- Bốn ô mặc định: Win Rate, K/D, ADR, Games.
- Nút upload và refresh có độ tương phản rõ hơn; nút menu vẫn giữ độ mờ thấp.
- Chân ảnh nhân vật được alpha-fade trên một dải dài, kết thúc trong suốt để hòa vào nền và loại bỏ đường cắt ngang.
- Khung ngoài giảm bo góc còn 13dp, viền 0.4dp với alpha thấp để nhẹ và ít thô hơn. Chữ nickname và số liệu dùng Saira fill-only, không vẽ stroke/outline.
- Cache hồ sơ/summary; làm mới nền bằng WorkManager mỗi 60 phút. Android có thể trì hoãn lịch chạy để tiết kiệm pin.
- Android API 26 trở lên. Dùng session `sn_s` được tạo từ trang Statnova trong WebView nội bộ. Nếu Statnova/Cloudflare yêu cầu Turnstile, người dùng tự hoàn tất xác minh trong trang đó; ứng dụng không giả lập hoặc vượt xác minh.

## Cách sử dụng

1. Build APK từ GitHub Actions và cài trên Android.
2. Mở danh sách Widgets của launcher, thêm **STRINOVA Player Stats**.
3. Chạm nút menu trên widget, nhập UID rồi nhấn **Lưu UID và Kết nối**.
4. Nếu Statnova yêu cầu xác minh, hoàn tất bước xác minh trong trang kết nối.
5. Chạm biểu tượng upload để thay ảnh nền; chạm refresh để cập nhật.
6. Chạm một trong bốn ô thống kê để chọn chỉ số khác. Nếu chỉ số đã nằm ở ô khác, hai ô sẽ hoán đổi.
7. Chạm vùng ảnh nhân vật để mở công cụ chỉnh; giữ và kéo ảnh trong khung, dùng thanh scale, X để hủy và ✓ để lưu.
8. Nút **ĐẶT LẠI SETTING** khôi phục vị trí/kích thước ảnh nhân vật mặc định; không xóa UID, session, ảnh nền hoặc bốn chỉ số đã chọn.

## Nguồn dữ liệu và phạm vi

- `career.ranked` trong profile API là thống kê career/season.
- `/summary` là thống kê trên những trận ranked Statnova đã lưu (ví dụ W/L/D, KDA, damage average, MVP/SVP, healing/round và taken/round).
- Hai nguồn có số trận khác nhau và không được cộng/trộn làm một.
- Một số dữ liệu Best Game và Skill Damage/Game được ưu tiên lấy từ các giá trị Statnova render trong DOM hồ sơ để khớp cách Statnova trình bày.
- API/DOM có thể thay đổi theo Statnova; nếu trường dữ liệu không có, ô hiển thị `—` thay vì tự gán 0.

## GitHub Actions

Workflow: `.github/workflows/build-apk.yml`

- JDK 17
- Gradle 8.9
- Build: `clean assembleDebug`
- Artifact: `Strinova-Stats-Public-v2.3.3-APK`
- Giữ nguyên cache key `strinova-stats-widget-debug-keystore-v1` để các lần build dùng cùng debug signing certificate khi GitHub Actions cache còn tồn tại.

## Lưu ý phát hành

- Artifact là APK debug-signed để sideload, chưa phải release-signed cho Google Play.
- Android chỉ cho cập nhật đè APK nếu applicationId và chữ ký giống bản đang cài. Nếu debug keystore cache bị mất hoặc APK cũ dùng key khác, có thể phải gỡ bản cũ một lần.
- Không nhúng cookie, token Turnstile hoặc thông tin đăng nhập cá nhân vào source/repository.
- Internal floating Activities chỉ được mở từ các thao tác widget; package không đăng ký `MAIN/LAUNCHER`.


## v2.3.2 – UI refinement
- Nickname enlarged (42sp full / 27sp compact) and its view height reduced to bring rank closer.
- Stats panel shortened (72dp full / 56dp compact); metric values reduced (21sp / 17sp).
- All three header action icons use equal 26dp touch visuals and 30% alpha.
- Version code 28, version name 2.3.2.


## v2.3.3 – final touch
- Thu nhỏ phần hình vẽ của ba icon Menu/Upload/Refresh đồng đều bằng cách tăng padding, giữ nguyên vùng chạm 26dp và alpha 30%.
- Dịch vị trí mặc định của nhân vật sang trái nhẹ; các offset/scale người dùng đã lưu vẫn được ưu tiên và không bị ghi đè.
- Version code 29, version name 2.3.3.
