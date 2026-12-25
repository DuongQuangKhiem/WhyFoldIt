# WhyFoldIt · 你折它干嘛 (Android Foldable Edition)

Ứng dụng giải trí & troll tương tác theo góc gập bản lề dành riêng cho **Vivo X Fold 5 / 6** và **Samsung Galaxy Z Fold 6 / 7 / 8** (lấy cảm hứng từ app *《你折它干嘛》* trên HarmonyOS).

## Tính năng chính
1. **Vỡ Màn Hình & Chảy Mực (碎屏与漏液模拟):**
   - Giả lập gãy tấm nền UTG, loang mực đen OLED và sọc laser xanh/hồng căn chỉnh chính xác theo trục bản lề (`FoldingFeature.bounds`).
   - Hỗ trợ 3 bẫy kích hoạt: *Mở ra là vỡ*, *Gập N lần*, *Hẹn giờ*.
   - Màn hình chính giả ngụy trang + âm thanh kính vỡ & rung haptic. Nhấn giữ 1.5 giây để thoát bẫy.
2. **Đàn Accordion Gập (折叠手风琴):** Kéo hơi bản lề kết hợp bấm hợp âm phát nhạc PCM thời gian thực.
3. **Khổng Tước Xòe Đuôi (孔雀开屏):** Lông công rực rỡ xòe dần theo góc mở `0°–180°`.
4. **Gỡ Bom Gập (折叠拆弹):** Giữ bản lề ổn định tại góc mục tiêu, tránh rung tay để cắt 3 dây bom trước khi hết giờ.
5. **Đôi Mắt Là Thước Đo (我的眼睛就是尺):** Thử thách gập đúng góc ngẫu nhiên bằng cảm giác.

## Công nghệ sử dụng
- **Kotlin + Jetpack Compose** (Adaptive layout cho cả màn ngoài Cover Screen và màn trong Unfolded Screen).
- **Android `Sensor.TYPE_HINGE_ANGLE`** (API 30+) đọc góc bản lề liên tục `0°–180°` và vận tốc góc.
- **Jetpack WindowManager (`FoldingFeature`)** tự động nhận diện trục bản lề dọc/ngang và trạng thái `HALF_OPENED` / `FLAT`.
- **AudioTrack PCM Synthesis:** Tự tổng hợp âm thanh kính vỡ, đàn accordion, chuông và tiếng nổ ngay trong code (APK siêu nhẹ).

## Build APK
```bash
./gradlew assembleRelease
```
File APK đầu ra nằm tại `app/build/outputs/apk/release/app-release.apk`.
