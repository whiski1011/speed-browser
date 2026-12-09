# Speed Browser

Trình duyệt Android nhẹ, chạy trên **GeckoView** (lõi của Firefox):

- Chặn quảng cáo & trình theo dõi (bộ chặn cài sẵn + có thể cài uBlock Origin)
- Chống theo dõi của Firefox, bảo vệ cookie toàn diện, Safe Browsing
- Chống chặn web bằng DNS mã hóa (DoH) — không cần VPN
- Tab dạng thẻ lớn, tab ẩn danh tách biệt, giao diện sáng / tối, thanh địa chỉ trên hoặc dưới

## Cài đặt
Tải tệp `.apk` mới nhất ở mục **Releases**. App tự kiểm tra cập nhật mỗi ngày.

## Tự động cập nhật bản vá bảo mật
Quy trình `.github/workflows/build.yml` chạy mỗi ngày: nếu Mozilla phát hành GeckoView mới,
nó tự nâng phiên bản, build, ký và tạo bản phát hành mới.

Cần 2 secret trong *Settings → Secrets and variables → Actions*:
- `SIGNING_KEYSTORE_B64` — khóa ký (keystore) mã hóa base64
- `SIGNING_PASSWORD` — mật khẩu của khóa ký
