# VoidScope (Fabric, Minecraft 1.21.11)

Mod **client** với giao diện riêng (neon tím, vát góc): ESP người chơi, ESP rương/hopper/đe..., phát hiện chunk đáng ngờ (stash/farm finder) và **Freecam**.

> ⚠️ Nhiều server cấm ESP/stash finder/freecam. Hãy kiểm tra luật server trước khi dùng và tự chịu trách nhiệm. Mod chỉ đọc dữ liệu server đã gửi cho client, không gửi gói tin nào thêm. Phần lớn mã được viết với sự hỗ trợ của AI.

## Tính năng
- **ESP người chơi:** khung góc/khung đầy, tên, khoảng cách, thanh máu, tracer, mũi tên khi ngoài màn hình, danh sách bạn bè đổi màu.
- **ESP khối:** rương, rương bẫy, rương Ender, thùng, shulker, hopper, đe, lò, spawner, dispenser/dropper. Bật/tắt và đổi màu từng loại.
- **Sus chunk:** đếm khối theo chunk (hopper ≥ 10, kho ≥ 12, spawner ≥ 3, đe ≥ 4, lò ≥ 16 — chỉnh được). Báo trong chat, marker trên màn hình, bảng ở góc, danh sách trong GUI có nút Copy tọa độ.
- **Freecam:** camera bay tự do, nhân vật đứng yên và **giữ nguyên hướng nhìn**. Chuột trái/phải (đào, đặt, đánh) vẫn theo hướng nhìn của nhân vật, không theo tâm freecam.

## Phím & lệnh
| Phím | Chức năng |
|---|---|
| **Right Shift** | Mở bảng cài đặt |
| **U** | Bật/tắt tổng |
| **G** | Bật/tắt Freecam |

Lệnh `/voidscope` (rút gọn `/vs`): `gui`, `toggle`, `freecam`, `players on|off`, `storage on|off`, `sus on|off`, `hud on|off`, `friend add|remove <tên>`, `friend list`, `list`, `clear`, `status`.

Freecam: **WASD** bay theo hướng nhìn camera, **Space** lên, **Shift** xuống, **Ctrl** tăng tốc ×3. Tốc độ chỉnh trong GUI (tab Hiển thị).

## Cách vẽ
ESP được vẽ lên HUD 2D bằng cách chiếu toạ độ thế giới ra màn hình (không dùng pipeline vẽ 3D), nên nhìn xuyên tường và chạy ổn định giữa các bản. Nếu khung lệch khi chạy/sprint, chỉnh "Bù FOV" trong tab Hiển thị.

## Giới hạn
- Chỉ thấy người chơi trong vùng thực thể server gửi, và chunk đã tải.
- Đe không phải block entity nên được quét theo section (chỉ các section có đe).
- Chunk tự nhiên (làng, hầm mỏ, dinh thự) có thể bị báo nhầm.
- Khi Freecam bật, hotbar/thanh máu của game bị ẩn (game ẩn chúng khi camera không phải người chơi).
- Rương đôi được tính là 2 rương.

## Build
GitHub Actions (đã có sẵn `.github/workflows/build.yml`): đưa toàn bộ thư mục lên repo → tab Actions → tải artifact `voidscope-jar`. Hoặc JDK 21 + Gradle 9.2.1: `gradle build`.
Cài khi chơi: Fabric Loader 0.18+, Fabric API, bỏ file `.jar` vào `mods`.
