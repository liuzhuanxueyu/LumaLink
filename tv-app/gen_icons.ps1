# 生成 App 图标（各密度 mipmap）与 Android TV 横幅（320x180），纯 System.Drawing，无外部依赖
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$res = Join-Path $root 'res'

function New-RoundedPath([single]$x, [single]$y, [single]$w, [single]$h, [single]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $r * 2
    $p.AddArc($x, $y, $d, $d, 180, 90)
    $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    return $p
}

function Get-Color([string]$hex) { return [System.Drawing.ColorTranslator]::FromHtml($hex) }

function Draw-Icon([System.Drawing.Graphics]$g, [single]$ox, [single]$oy, [single]$s) {
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality

    # 圆角渐变底
    $bgPath = New-RoundedPath $ox $oy $s $s ($s * 0.22)
    $rect = New-Object System.Drawing.RectangleF $ox, $oy, $s, $s
    $bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, (Get-Color '#2563EB'), (Get-Color '#0EA5E9'), 45
    $g.FillPath($bg, $bgPath)

    $white = New-Object System.Drawing.SolidBrush (Get-Color '#FFFFFF')
    $ink = New-Object System.Drawing.SolidBrush (Get-Color '#0B1220')
    $cyan = New-Object System.Drawing.SolidBrush (Get-Color '#38BDF8')
    $amber = New-Object System.Drawing.SolidBrush (Get-Color '#FBBF24')

    # 电视机身（白色圆角矩形）
    $body = New-RoundedPath ($ox + $s * 0.13) ($oy + $s * 0.16) ($s * 0.74) ($s * 0.50) ($s * 0.075)
    $g.FillPath($white, $body)
    # 屏幕
    $screen = New-RoundedPath ($ox + $s * 0.175) ($oy + $s * 0.205) ($s * 0.65) ($s * 0.41) ($s * 0.045)
    $g.FillPath($ink, $screen)
    # 底座支架
    $neck = New-Object System.Drawing.RectangleF ($ox + $s * 0.44), ($oy + $s * 0.66), ($s * 0.12), ($s * 0.085)
    $g.FillRectangle($white, $neck)
    $base = New-RoundedPath ($ox + $s * 0.29) ($oy + $s * 0.745) ($s * 0.42) ($s * 0.07) ($s * 0.035)
    $g.FillPath($white, $base)

    # 屏幕里：上箭头（青） + 下箭头（琥珀）
    # 上箭头：中心 x=0.385，头 y 0.285~0.40，杆 0.40~0.555
    $up = New-Object System.Drawing.Drawing2D.GraphicsPath
    $up.AddPolygon([System.Drawing.PointF[]]@(
        (New-Object System.Drawing.PointF ($ox + $s * 0.385), ($oy + $s * 0.275)),
        (New-Object System.Drawing.PointF ($ox + $s * 0.300), ($oy + $s * 0.405)),
        (New-Object System.Drawing.PointF ($ox + $s * 0.470), ($oy + $s * 0.405))
    ))
    $g.FillPath($cyan, $up)
    $g.FillRectangle($cyan, ($ox + $s * 0.352), ($oy + $s * 0.40), ($s * 0.066), ($s * 0.165))

    # 下箭头：中心 x=0.615，杆 0.265~0.42，头 0.42~0.55
    $g.FillRectangle($amber, ($ox + $s * 0.582), ($oy + $s * 0.265), ($s * 0.066), ($s * 0.165))
    $down = New-Object System.Drawing.Drawing2D.GraphicsPath
    $down.AddPolygon([System.Drawing.PointF[]]@(
        (New-Object System.Drawing.PointF ($ox + $s * 0.615), ($oy + $s * 0.555)),
        (New-Object System.Drawing.PointF ($ox + $s * 0.530), ($oy + $s * 0.425)),
        (New-Object System.Drawing.PointF ($ox + $s * 0.700), ($oy + $s * 0.425))
    ))
    $g.FillPath($amber, $down)
}

function New-Icon([int]$size, [string]$path) {
    $bmp = New-Object System.Drawing.Bitmap $size, $size, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.Clear([System.Drawing.Color]::Transparent)
    Draw-Icon $g 0 0 $size
    $g.Dispose()
    $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
}

$densities = @{ 'mdpi' = 48; 'hdpi' = 72; 'xhdpi' = 96; 'xxhdpi' = 144; 'xxxhdpi' = 192 }
foreach ($k in $densities.Keys) {
    $dir = Join-Path $res ("mipmap-" + $k)
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $out = Join-Path $dir 'ic_launcher.png'
    New-Icon $densities[$k] $out
    Write-Output ("icon " + $k + " " + $densities[$k] + "px")
}

# TV banner 320x180
$bw = 320; $bh = 180
$bmp = New-Object System.Drawing.Bitmap $bw, $bh
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$rect = New-Object System.Drawing.Rectangle 0, 0, $bw, $bh
$bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, (Get-Color '#1E3A8A'), (Get-Color '#0EA5E9'), 20
$g.FillRectangle($bg, $rect)
Draw-Icon $g 18 44 92
$titleFont = New-Object System.Drawing.Font 'Segoe UI', 36, ([System.Drawing.FontStyle]::Bold), ([System.Drawing.GraphicsUnit]::Pixel)
$subFont = New-Object System.Drawing.Font 'Microsoft YaHei', 14, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
$white = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::White)
$soft = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(215, 255, 255, 255))
$g.DrawString('LumaLink', $titleFont, $white, 120, 44)
$g.DrawString('手机 · 电脑 ⇄ 电视', $subFont, $soft, 123, 100)
$g.DrawString('局域网直传 · 无广告', $subFont, $soft, 123, 124)
$g.Dispose()
$banner = Join-Path $res 'drawable\tv_banner.png'
$bmp.Save($banner, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()
Write-Output ('banner ' + $bw + 'x' + $bh)
Get-ChildItem $res -Recurse -Filter *.png | ForEach-Object { Write-Output ($_.FullName.Substring($root.Length + 1) + ' ' + $_.Length) }