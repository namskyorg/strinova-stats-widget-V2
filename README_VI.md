# STRINOVA Stats Widget Public v2.2.0

Bản public dành cho cộng đồng Strinova. APK không khóa vào UID của người tạo project: mỗi người cài ứng dụng, nhập UID trong game của chính mình và nhận dữ liệu từ hồ sơ Statnova tương ứng.

## Tính năng

- Menu UID mở dưới dạng cửa sổ nổi nhỏ ngay từ Widget; không cần vào một màn hình ứng dụng toàn trang để đổi UID. APK không tạo shortcut ứng dụng thông thường.
- Nhập UID Strinova (4–15 chữ số); Profile API được gọi theo UID đã nhập, không có UID người chơi mẫu hard-code. Summary API không còn được gọi vì không đóng góp dữ liệu cho Widget hiện tại.
- Một thiết bị sử dụng một UID đang được chọn cho tất cả widget trên thiết bị đó. Người khác có thể cài cùng APK trên thiết bị riêng và nhập UID riêng.
- Khởi tạo anonymous session qua trang Statnova trong WebView nội bộ; dùng cookie `sn_s` do Statnova cấp cho Profile API. Không nhúng token/cookie cá nhân vào APK.
- Không yêu cầu mật khẩu Statnova/Discord. Nếu Cloudflare/Turnstile yêu cầu thao tác xác minh, ứng dụng hiện trang để người dùng hoàn tất; không giả lập hoặc vượt Turnstile.
- Tên người chơi, cấp, TOP và rank badge được lấy từ hồ sơ Statnova của UID đã chọn. ELO không hiển thị để tránh dùng nhầm `grade_score`.
- Main-character artwork được lấy riêng từ hero image trong hồ sơ Statnova, không dùng ảnh nhân vật cố định.
- Background mặc định là `home-map.webp` do người dùng cung cấp. Nửa trái có gradient alpha để wallpaper điện thoại xuyên qua; phía phải giữ ảnh rõ hơn.
- Nút upload nhỏ trên widget mở trình chọn ảnh của Android. Ảnh riêng được lưu cục bộ trên thiết bị; không tải lên máy chủ. Nếu chưa chọn ảnh riêng hoặc khôi phục mặc định, app dùng Home-map.
- Thanh thống kê soft-glass lấy màu chủ đạo từ hình nền hệ thống Android, pha tối để nội dung dễ đọc.
- Menu, upload và refresh dùng icon đơn sắc, không có capsule/nền/nhãn. Menu mở bảng UID nổi; upload mở trình chọn ảnh nền trực tiếp.
- Hai layout lớn và compact; tự đổi theo kích thước widget. Người dùng chọn đúng 4 chỉ số trong danh mục 28 mục: Season · Ranked, Last 322 Ranked và kỷ lục Best Game; các phạm vi được giữ riêng.
- Các chỉ số lõi (Games, Win Rate, K/D, ADR) lấy từ Profile API. Chỉ số mở rộng được đọc từ nhãn/giá trị thật trên DOM hồ sơ Statnova trong lúc khởi tạo session; nếu Statnova đổi bố cục trang, các mục mở rộng có thể tạm hiển thị `—` cho đến khi cập nhật parser.
- Lịch làm mới nền là 60 phút/lần theo WorkManager; Android vẫn có thể trì hoãn do chế độ tiết kiệm pin.
- Cache dữ liệu khi mất mạng; Widget giữ dữ liệu cũ khi API không khả dụng.
- Hỗ trợ Android API 26 trở lên; không phụ thuộc Xiaomi/HyperOS. Launcher icon hỗ trợ adaptive icon.
- Font Saira dùng Android Downloadable Fonts provider; nếu thiết bị không có Google Fonts provider thì hệ thống có thể dùng font thay thế.

## Cách cài đặt và sử dụng

1. Cài APK từ GitHub Actions Artifact.
2. Thêm **STRINOVA Stats** từ danh sách Widgets của launcher Android.
3. Chạm icon menu ở hàng nút trên Widget, nhập UID và nhấn **Lưu UID và Kết nối**.
4. Nếu Cloudflare yêu cầu xác minh, hoàn tất trên trang xác minh nội bộ.
5. Chạm icon upload để thay ảnh nền; chạm icon refresh để cập nhật dữ liệu.
6. Chạm vùng ảnh nhân vật để mở khung căn chỉnh. Nhấn giữ ảnh trong khung rồi kéo; dùng thanh kích thước, X để hủy hoặc ✓ để lưu.
7. Trong menu, nút **Đặt lại banner** khôi phục vị trí và kích thước nhân vật mặc định.

## Tài nguyên hình ảnh

- `home_map_original.webp`: bản gốc của Home-map do người dùng cung cấp, giữ nguyên byte.
- `widget_bg.webp`: bản Home-map đã tạo gradient alpha bên trái, dùng làm background mặc định.
- `ic_upload_action.png`: icon upload do người dùng cung cấp, hiển thị ở opacity 20%.
- `ic_refresh_action.png`: icon refresh, hiển thị ở opacity 20%.
- `mipmap-*` và `mipmap-anydpi-v26`: app icon do người dùng cung cấp, gồm icon adaptive cho launcher hỗ trợ.
- Main character và rank badge: tải độc lập theo URL được phát hiện trong hồ sơ Statnova của UID hiện tại.

## GitHub Actions

Workflow: `.github/workflows/build-apk.yml`

- JDK 17
- Gradle 8.9
- Build: `clean assembleDebug`
- Artifact: `Strinova-Stats-Public-v2.2.0-APK`
- Dùng cache key `strinova-stats-widget-debug-keystore-v1`; giữ nguyên key này để các lần build tiếp theo dùng cùng chứng thư ký APK khi GitHub Actions cache còn hiệu lực.

## Giới hạn phát hành

- APK GitHub Actions là debug-signed sideload build, chưa phải bản release-signed dành cho Google Play.
- Một thiết bị lưu một UID người chơi đang chọn; nhiều người dùng trên các thiết bị khác nhau có thể sử dụng cùng APK với UID riêng.
- Khả năng tự khởi tạo session phụ thuộc vào Statnova/Cloudflare. Nếu Turnstile yêu cầu tương tác, người dùng phải hoàn tất xác minh trên màn hình trong ứng dụng.
- Không đưa cookie/session, token Turnstile hoặc thông tin đăng nhập cá nhân vào mã nguồn/repository.


## Widget-only edition note

This package installs a native Android home-screen widget. It does not register a MAIN/LAUNCHER activity, so it will not add a normal app shortcut to the launcher. The internal floating menu and adjustment Activity are launched only by controls on the Widget. Add the widget from the device launcher’s Widgets picker.


## Widget-only packaging correction (2.0.2)

The public edition remains a native Android home-screen widget, following the prior Chika widget model. The internal MainActivity is retained only as a compact floating UID menu and user-action surface; its MAIN/LAUNCHER intent filter is removed, so no normal app-drawer launcher shortcut is created. Add the widget through the launcher Widgets picker. The APK is only the Android installation package that carries the widget.


## v2.0.2 – Fix ảnh nhân vật
- Không còn phụ thuộc selector `[data-hero-art]` không ổn định.
- Tự dò ảnh profile theo đường dẫn `/game/art/*.webp`, ưu tiên ảnh hiển thị lớn nhất; có hỗ trợ trường hợp ảnh được đặt bằng CSS background.
- Rank badge tiếp tục được dò riêng từ `/game/badge/*.webp`.


## v2.1.0 – Tối ưu giao diện và lựa chọn chỉ số

- Làm lại màn hình thiết lập theo các nhóm Hồ sơ người chơi, Giao diện Widget và Chỉ số hiển thị; dùng các thẻ phẳng, viền mảnh, màu navy/gold/red, tránh gradient và hiệu ứng trang trí nặng.
- Có bộ chọn 4/4 chỉ số từ 28 mục được đọc từ HTML Statnova đã cung cấp. `SEASON · RANKED`, `LAST 322 RANKED` và `BEST GAME RECORDS` được giữ tách biệt.
- Chuyển bảng stats sang bốn ImageView vẽ chữ bằng bitmap anti-aliased, có hai viền mảnh lấy màu từ `WallpaperColors`; không phụ thuộc TextView stroke vốn không được RemoteViews hỗ trợ trực tiếp.
- Mở rộng vùng chữ ở layout compact sang phải 12dp; layout lớn giữ cấu trúc gần bản trước.
- Tăng bo góc khung ngoài lên 25dp; giảm lớp sáng trên panel glass để bỏ dải sáng nửa trên; panel dùng lớp tint bán trong suốt theo màu wallpaper. RemoteViews không hỗ trợ blur nền thực, nên đây là glass giả lập bằng tint + highlight + border.
- Giải mã ảnh nhân vật ở kích thước lớn hơn và dùng phép vẽ có lọc khi tạo ảnh; giúp giảm răng cưa khi co/giãn, nhưng không thể khôi phục chi tiết đã mờ trong ảnh nguồn Statnova.
- Chu kỳ làm mới WorkManager đổi từ 30 lên 60 phút; bỏ Summary API.
- VersionCode 23 / VersionName 2.1.0. Giữ nguyên applicationId `net.namsky.strinovastats`.

## Lỗi xung đột khi cài đè APK

Android chỉ cho cập nhật APK cùng applicationId khi chứng thư ký giống nhau. Workflow giữ một debug keystore thông qua GitHub Actions cache key cố định. Nếu APK đang cài được build bằng một debug key khác, cần gỡ APK cũ một lần rồi cài APK mới; các bản build sau từ cùng workflow sẽ cập nhật đè được miễn là cache ký còn nguyên. Nếu cache bị mất và key mới được sinh ra, Android có thể lại báo xung đột chữ ký. Đây là giới hạn của debug-signed sideload build; muốn giữ chữ ký lâu dài nên chuyển sang keystore release riêng và lưu an toàn bằng GitHub Secrets.


## v2.2.0 – Căn chỉnh banner và menu nổi

- Chuyển menu nhập UID thành cửa sổ nổi nhỏ, dùng màu nhấn được pha theo màu wallpaper hệ thống; menu chỉ có trường UID, mô tả vị trí các chức năng tương lai và nút đặt lại banner.
- Đưa icon menu vào vị trí ngay bên trái icon upload; không thêm logo hoặc nút trang trí mới.
- Ảnh nhân vật được dựng thành một lớp bitmap trong suốt bao phủ toàn bộ khung Widget, bảo toàn tỷ lệ ảnh và cho phép dịch chuyển/thu phóng theo thiết lập cục bộ.
- Chạm vùng ảnh nhân vật mở khung căn chỉnh. Trong khung, nhấn giữ ảnh rồi kéo để thay đổi vị trí; thanh ngang điều chỉnh kích thước; X hủy và ✓ lưu. Vùng preview dùng tỷ lệ gần với kích thước Widget hiện tại.
- Nút Đặt lại banner xóa offset và scale tùy chỉnh, khôi phục bố cục mặc định; không xóa UID, session hoặc ảnh nền.
- Tên người chơi không còn bị cắt cứng ở 22 ký tự; hệ thống tự giảm cỡ chữ theo chiều rộng, chỉ dùng dấu ba chấm nếu vẫn không vừa ở cỡ tối thiểu.
- VersionCode 24 / VersionName 2.2.0; giữ nguyên applicationId `net.namsky.strinovastats` và workflow debug signing cache key.

**Giới hạn tương tác:** Android `RemoteViews` của AppWidget không cung cấp callback kéo/giữ trực tiếp trên launcher. Vì vậy người dùng chạm vùng ảnh để mở khung căn chỉnh nhỏ; thao tác nhấn giữ và kéo diễn ra bên trong khung này.
