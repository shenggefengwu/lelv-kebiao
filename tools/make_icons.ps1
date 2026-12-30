# 乐律课表图标生成：把 Seedream 透明前景合成为自适应图标前景 + 各密度启动图标
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$res = Join-Path $root "app\src\main\res"
$raw = Join-Path $res "drawable-nodpi\ic_launcher_foreground_raw.png"
$fgOut = Join-Path $res "drawable-xxxhdpi\ic_launcher_foreground.png"
New-Item -ItemType Directory -Force -Path (Split-Path $fgOut) | Out-Null

$rawBmp = [System.Drawing.Bitmap]::FromFile($raw)

function New-Canvas([int]$size) {
    $bmp = New-Object System.Drawing.Bitmap($size, $size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
    return @{ Bitmap = $bmp; Graphics = $g }
}

# 1) 自适应前景：108dp 画布（432px@4x），主体缩到中央安全区（约 62%），四周留透明
$fg = New-Canvas 432
$target = [int](432 * 0.68)
$scale = $target / [double]($rawBmp.Width)
$dw = [int]($rawBmp.Width * $scale)
$dh = [int]($rawBmp.Height * $scale)
$dx = [int]((432 - $dw) / 2)
$dy = [int]((432 - $dh) / 2) + 6
$fg.Graphics.DrawImage($rawBmp, $dx, $dy, $dw, $dh)
$fg.Graphics.Dispose()
$fg.Bitmap.Save($fgOut, [System.Drawing.Imaging.ImageFormat]::Png)
$fg.Bitmap.Dispose()
$fgImg = [System.Drawing.Image]::FromFile($fgOut)

function Add-RoundRect([System.Drawing.Drawing2D.GraphicsPath]$path, [single]$x, [single]$y, [single]$w, [single]$h, [single]$r) {
    $d = $r * 2
    $path.AddArc($x, $y, $d, $d, 180, 90)
    $path.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $path.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $path.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $path.CloseFigure()
}

# 2) 各密度传统图标：渐变圆角底 + 前景
$sizes = @{ "mdpi" = 48; "hdpi" = 72; "xhdpi" = 96; "xxhdpi" = 144; "xxxhdpi" = 192 }
foreach ($k in $sizes.Keys) {
    $s = [int]($sizes[$k] * 2.25)  # 432 基准再缩放，保证细线清晰
    $c = New-Canvas $s
    $g = $c.Graphics
    $rect = New-Object System.Drawing.RectangleF(0, 0, $s, $s)
    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    Add-RoundRect $path 0 0 $s $s ($s * 0.235)
    $brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush($rect, [System.Drawing.Color]::FromArgb(255, 246, 251, 255), [System.Drawing.Color]::FromArgb(255, 190, 217, 247), 60.0)
    $g.FillPath($brush, $path)
    $brush.Dispose()
    $art = [int]($s * 0.88)
    $ax = [int](($s - $art) / 2)
    $g.DrawImage($fgImg, $ax, $ax, $art, $art)
    $g.Dispose()
    $dir = Join-Path $res "mipmap-$k"
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $final = New-Object System.Drawing.Bitmap($sizes[$k], $sizes[$k], [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g2 = [System.Drawing.Graphics]::FromImage($final)
    $g2.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g2.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g2.DrawImage($c.Bitmap, 0, 0, $sizes[$k], $sizes[$k])
    $g2.Dispose()
    $final.Save((Join-Path $dir "ic_launcher.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $final.Save((Join-Path $dir "ic_launcher_round.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $final.Dispose()
    $c.Bitmap.Dispose()
}

$rawBmp.Dispose()
$fgImg.Dispose()
Write-Output "icons done"