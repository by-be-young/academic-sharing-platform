/** 学科模型的正交投影。按观察方位从后向前画网格，再叠放场站和近景。
 * 坐标统一在 760 × 540 的图版内，便于和外层标尺对齐。 */
type Point = [number, number]
type Rgb = [number, number, number]
const tau = Math.PI * 2
const clamp = (t: number) => Math.max(0, Math.min(1, t))

function seed(a: number, b: number) {
    const value = Math.sin(a * 127.1 + b * 311.7) * 43758.5453
    return value - Math.floor(value)
}

// 连续噪声叠加出不同尺度的山脊，同一场景在旋转与缩放时保持地貌不变。
function noise(x: number, y: number) {
    const xi = Math.floor(x), yi = Math.floor(y)
    const smooth = (t: number) => t * t * (3 - 2 * t)
    const u = smooth(x - xi), v = smooth(y - yi)
    const row = (b: number) => seed(xi, b) * (1 - u) + seed(xi + 1, b) * u
    return row(yi) * (1 - v) + row(yi + 1) * v
}

function altitude(x: number, y: number, scene: number) {
    const d = Math.hypot(x, y)
    let ridge = 0
    for (let k = 0; k < 5; k++) {
        const scale = 2 ** k
        const sample = noise(x * scale * 2 + 11 * scene + 7, y * scale * 2 + 2)
        ridge += (0.5 - Math.abs(sample - 0.5)) * 106 / scale
    }
    const edge = clamp((1.18 - d) * 1.4)
    const slope = 9 + edge * (43 + ridge - d * 28 + 26 * Math.cos(5 * x - 3 * y + scene))
    const plateau = clamp((d - .31) * 4)
    return 106 * (1 - plateau) + Math.max(3, slope) * plateau
}

/** 高度场只与学科、采样密度和翻转方向有关，与旋转角度无关；按此缓存，拖动和回正时不再重算噪声。 */
const heightCache = new Map<string, Float32Array>()
function heightField(scene: number, n: number, sx: number, sy: number): Float32Array {
    const key = `${scene}|${n}|${sx}|${sy}`
    const cached = heightCache.get(key)
    if (cached) return cached
    const field = new Float32Array((n + 1) * (n + 1))
    for (let i = 0; i <= n; i++) {
        const x = (2 * i / n - 1) * sx
        for (let j = 0; j <= n; j++) {
            field[i * (n + 1) + j] = altitude(x, (2 * j / n - 1) * sy, scene)
        }
    }
    if (heightCache.size >= 24) heightCache.clear()
    heightCache.set(key, field)
    return field
}

function parseColor(raw: string): Rgb | null {
    const s = raw.trim().toLowerCase()
    if (s.startsWith('#')) {
        const hex = s.slice(1)
        if (hex.length === 3) return [0, 1, 2].map((i) => parseInt(hex[i]! + hex[i]!, 16)) as Rgb
        if (hex.length === 6) return [0, 2, 4].map((i) => parseInt(hex.slice(i, i + 2), 16)) as Rgb
        return null
    }
    const match = s.match(/^rgba?\(([^)]+)\)$/)
    if (!match) return null
    const parts = match[1]!.split(/[\s,/]+/).filter(Boolean).map(Number)
    if (parts.length < 3 || parts.some(Number.isNaN)) return null
    return [parts[0]!, parts[1]!, parts[2]!]
}

interface Palette {
    key: string
    ink: string
    white: string
    graphite: string
    yellow: string
    /** 32 级地形明暗色：把 color-mix 预先换算成 rgb()，避免每格绘图都让画布重新解析颜色函数。 */
    tones: string[]
}
let paletteCache: Palette | undefined
function readPalette(canvas: HTMLCanvasElement): Palette {
    const style = getComputedStyle(canvas)
    const value = (name: string) => style.getPropertyValue('--asp-' + name).trim()
    const ink = value('model-ink'), white = value('model-white')
    const graphite = value('model-steel'), yellow = value('signal')
    const key = [ink, white, graphite, yellow].join('|')
    if (paletteCache?.key === key) return paletteCache
    const inkRgb = parseColor(ink), whiteRgb = parseColor(white)
    const tones = Array.from({ length: 32 }, (_, i) => {
        const weight = 8 + i * 2.9
        if (inkRgb && whiteRgb) {
            const t = weight / 100
            const channel = (a: number, b: number) => Math.round(a + (b - a) * t)
            return `rgb(${channel(inkRgb[0], whiteRgb[0])},${channel(inkRgb[1], whiteRgb[1])},${channel(inkRgb[2], whiteRgb[2])})`
        }
        return 'color-mix(in srgb, ' + white + ' ' + weight + '%, ' + ink + ')'
    })
    paletteCache = { key, ink, white, graphite, yellow, tones }
    return paletteCache
}

export function drawTerrain(canvas: HTMLCanvasElement, scene: number, angle: number, moving: boolean) {
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    const c = ctx
    const palette = readPalette(canvas)
    const { ink, white, yellow, graphite, tones } = palette
    const scale = canvas.width / 760
    c.setTransform(1, 0, 0, 1, 0, 0)
    c.clearRect(0, 0, canvas.width, canvas.height)
    c.setTransform(scale, 0, 0, scale, 0, 0)
    c.lineJoin = 'round'
    const cos = Math.cos(angle), sin = Math.sin(angle)
    const project = (x: number, y: number, h: number): Point =>
        [380 + (x * cos - y * sin) * 218, 340 + (x * sin + y * cos) * 94 - h]
    function path(points: Point[], fill: string, line = ink, width = 1) {
        c.beginPath()
        for (const [x, y] of points) c.lineTo(x, y)
        if (fill) { c.closePath(); c.fillStyle = fill; c.fill() }
        if (line) { c.strokeStyle = line; c.lineWidth = width; c.stroke() }
    }
    function ellipse(x: number, y: number, rx: number, ry: number, fill: string, line = ink, width = 1) {
        c.beginPath()
        c.ellipse(x, y, rx, ry, 0, 0, tau)
        if (fill) { c.fillStyle = fill; c.fill() }
        if (line) { c.strokeStyle = line; c.lineWidth = width; c.stroke() }
    }
    // 同色图元合并成单条路径一次绘制，避免成千上万次独立的画笔状态切换。
    function drawSegments(flat: number[], line: string, width: number) {
        if (!flat.length) return
        c.beginPath()
        for (let k = 0; k < flat.length; k += 4) {
            c.moveTo(flat[k]!, flat[k + 1]!)
            c.lineTo(flat[k + 2]!, flat[k + 3]!)
        }
        c.strokeStyle = line
        c.lineWidth = width
        c.stroke()
    }
    function drawTriangles(flat: number[], fill: string) {
        if (!flat.length) return
        c.beginPath()
        for (let k = 0; k < flat.length; k += 6) {
            c.moveTo(flat[k]!, flat[k + 1]!)
            c.lineTo(flat[k + 2]!, flat[k + 3]!)
            c.lineTo(flat[k + 4]!, flat[k + 5]!)
            c.lineTo(flat[k]!, flat[k + 1]!)
        }
        c.fillStyle = fill
        c.fill()
    }
    function drawQuads(flat: number[], fill: string, line: string, width: number) {
        if (!flat.length) return
        c.beginPath()
        for (let k = 0; k < flat.length; k += 8) {
            c.moveTo(flat[k]!, flat[k + 1]!)
            c.lineTo(flat[k + 2]!, flat[k + 3]!)
            c.lineTo(flat[k + 4]!, flat[k + 5]!)
            c.lineTo(flat[k + 6]!, flat[k + 7]!)
            c.lineTo(flat[k]!, flat[k + 1]!)
        }
        c.fillStyle = fill
        c.fill()
        if (line) {
            c.strokeStyle = line
            c.lineWidth = width
            c.stroke()
        }
    }
    // 地层切面平行于方形底座，迎光面较浅。最下层作为模型底板。
    const sx = sin < 0 ? -1 : 1, sy = cos < 0 ? -1 : 1
    for (const side of [0, 1]) {
        const edge = (t: number, z: number) => side ? project(sx, t, z) : project(t, sy, z)
        const strip = (z: number, height: number, fill: string) => path([
            edge(-1, z), edge(1, z), edge(1, z - height), edge(-1, z - height),
        ], fill, ink, .8)
        strip(-31, 9, ink)
        strip(-27, 4, white)
        strip(-22, 5, side ? graphite : white)
        strip(-18, 4, ink)
        const rim: Point[] = []
        for (let i = 0; i <= 120; i++) {
            const t = i / 60 - 1
            const h = side ? altitude(sx, t, scene) : altitude(t, sy, scene)
            rim.push(edge(t, h))
        }
        path([...rim, edge(1, -18), edge(-1, -18)], side ? graphite : white)
        const thin: number[] = [], heavy: number[] = []
        for (let i = 1; i < rim.length; i++) {
            const top = rim[i]!
            const bottom = edge(i / 60 - 1, -18)
            const target = i % 5 ? thin : heavy
            target.push(top[0], top[1], bottom[0], bottom[1])
        }
        drawSegments(thin, ink, .42)
        drawSegments(heavy, ink, 1)
        for (let i = 0; i < 3; i++) strip(-3 - 5 * i, .7, ink)
        if (!side) strip(-23, 3, yellow)
    }

    // 高度场按学科与采样密度缓存；拖动时用 44 格低密度，静置时用 128 格精绘。
    const n = moving ? 44 : 128
    const span = n + 1
    const field = heightField(scene, n, sx, sy)
    // 行 i 对应 x 采样，列 j 对应 y 采样；投影的 x/y 分量分别按两个方向预展开。
    const px = new Float32Array(span * span), py = new Float32Array(span * span)
    const ySin = new Float32Array(span), yCos = new Float32Array(span)
    for (let j = 0; j < span; j++) {
        const y = (2 * j / n - 1) * sy
        ySin[j] = y * sin * 218
        yCos[j] = y * cos * 94
    }
    for (let i = 0; i < span; i++) {
        const x = (2 * i / n - 1) * sx
        const rowX = 380 + x * cos * 218
        const rowY = 340 + x * sin * 94
        for (let j = 0; j < span; j++) {
            const idx = i * span + j
            px[idx] = rowX - ySin[j]!
            py[idx] = rowY + yCos[j]! - field[idx]!
        }
    }
    // 从模型墨色到纸白插值，光照与全局主题分开，暗底也能识别地形。
    const quads: number[][] = Array.from({ length: 32 }, () => [])
    const contours: number[] = []
    for (let i = 0; i < n; i++) {
        for (let j = 0; j < n; j++) {
            const p = i * span + j, q = p + span, r = q + 1, s = p + 1
            const zp = field[p]!, zq = field[q]!, zr = field[r]!, zs = field[s]!
            const dx = (zq - zp + zr - zs) * n / 880
            const dy = (zs - zp + zr - zq) * n / 880
            const tone = clamp(.80 + .35 * (dx * sx * cos - dy * sy * sin) - .27 * (Math.abs(dx) + Math.abs(dy)))
            quads[Math.round(tone * 31)]!.push(
                px[p]!, py[p]!, px[q]!, py[q]!, px[r]!, py[r]!, px[s]!, py[s]!,
            )
            // 沿四边插值求等高线交点，避免整格画线产生锯齿。
            if (moving) continue
            const low = Math.min(zp, zq, zr, zs), high = Math.max(zp, zq, zr, zs)
            for (let z = Math.ceil(low / 12) * 12; z < high; z += 12) {
                const line: Point[] = []
                const loop = [p, q, r, s, p]
                for (let k = 0; k < 4; k++) {
                    const from = loop[k]!, to = loop[k + 1]!
                    const zf = field[from]!, zt = field[to]!
                    if ((zf > z) === (zt > z)) continue
                    const ratio = (z - zf) / (zt - zf)
                    line.push([
                        px[from]! + (px[to]! - px[from]!) * ratio,
                        py[from]! + (py[to]! - py[from]!) * ratio,
                    ])
                }
                if (line.length === 2) contours.push(line[0]![0], line[0]![1], line[1]![0], line[1]![1])
            }
        }
    }
    for (let t = 0; t < 32; t++) drawQuads(quads[t]!, tones[t]!, tones[t]!, .85)
    if (contours.length) drawSegments(contours, graphite, .5)

    // 林木按固定地表坐标布置，山顶留出观测台，前排避让建筑。
    const shadows: number[] = [], crowns: number[] = []
    for (let i = 1; i < 440; i++) {
        const x = Math.sin(i * 332) * .97, y = Math.cos(i * 113) * .97
        if (Math.hypot(x, y) < .56 || noise(x * 4, y * 4) < .45) continue
        const [u, v] = project(x, y, altitude(x, y, scene))
        const h = 5 + i % 14
        shadows.push(u + 1, v, u - h * .75, v + 1, u, v - 2)
        crowns.push(u - h * .17, v, u, v - h, u + h * .17, v)
    }
    drawTriangles(shadows, graphite)
    drawTriangles(crowns, ink)

    // 分层圆形地基、环形检修栏杆和随视角转动的刻度。
    function drum(y: number, radius: number, height: number, fill: string) {
        ellipse(380, y + height, radius, radius * .39, fill)
        c.fillStyle = fill
        c.fillRect(380 - radius, y, radius * 2, height)
        const edgeHeavy: number[] = [], thin: number[] = [], thick: number[] = []
        for (let i = 0; i <= 80; i++) {
            const t = i * Math.PI / 80
            const x = 380 + radius * Math.cos(t), v = y + radius * Math.sin(t) * .39
            const target = i < 25 ? edgeHeavy : i % 4 ? thin : thick
            target.push(x, v, x, v + height)
        }
        drawSegments(edgeHeavy, ink, 1.8)
        drawSegments(thin, ink, .28)
        drawSegments(thick, ink, 1)
        ellipse(380, y, radius, radius * .39, white, ink, 1.5)
    }
    drum(223, 84, 14, white)
    drum(209, 66, 14, yellow)
    const ticks: number[] = []
    for (let i = 0; i < 44; i++) {
        const t = i * tau / 44 + angle
        const x = 380 + 83 * Math.cos(t), y = 223 + 32 * Math.sin(t)
        ticks.push(x, y, x, y - 7)
    }
    drawSegments(ticks, ink, 1)
    ellipse(380, 216, 83, 32, '')
    drum(186, 48, 23, graphite)
    if (scene === 0) {
        // 抛物面天线由同心环和径向肋条组成，馈源三脚架跟随方位转动。
        path([[348, 186], [365, 130], [394, 130], [412, 186], [388, 191], [379, 153], [370, 191]], white, ink, 2)
        path([[388, 191], [379, 153], [386, 142], [400, 188]], graphite)
        ellipse(380, 145, 17, 16, yellow, ink, 2)
        c.save()
        c.translate(380, 108)
        // 天线朝向与地表投影共用同一方位角，避免旋转时建筑与地面反向。
        c.rotate(0.32 * Math.sin(angle))
        const depth = 17 + 15 * (1 + Math.cos(angle))
        c.translate(0, 34 - depth)
        for (let i = 0; i <= 16; i++) {
            const r = .12 + .88 * i / 16
            ellipse(0, (1 - r * r) * 42, r * 97, r * depth, i % 3 ? white : graphite, ink, .8)
        }
        ellipse(0, 0, 97, depth, white, ink, 2)
        for (let i = 1; i <= 7; i++) ellipse(0, 0, 12 * i, depth * i / 8, '', graphite, .6)
        const ribs: number[] = []
        for (let i = 0; i < 40; i++) {
            const t = i * tau / 40
            ribs.push(0, 0, 97 * Math.cos(t), depth * Math.sin(t))
        }
        drawSegments(ribs, graphite, .7)
        path([[-80, 0], [0, -68], [82, 0]], '', ink, 3)
        path([[0, depth], [0, -68]], '', ink, 3)
        path([[-7, -62], [-5, -76], [5, -76], [7, -62]], yellow, ink, 2)
        c.restore()
    } else if (scene === 1) {
        drum(149, 66, 35, white)
        for (let i = 0; i < 25; i++) {
            const t = i * Math.PI / 50
            ellipse(380, 148 - 68 * Math.sin(t), 66 * Math.cos(t), 26 * Math.cos(t), white, graphite, .9)
        }
        const tilt = Math.cos(angle) * 60
        path([[371, 80], [367 + tilt, 115], [367 + tilt, 170], [392 + tilt, 170], [392 + tilt, 115], [389, 80]], ink)
        ellipse(380 + tilt, 126, 15, 17, yellow, ink, 2)
        ellipse(380 + tilt, 126, 10, 12, ink)
    } else {
        for (let i = -1; i <= 1; i++) {
            const x = 380 + 40 * i, h = i ? 118 + 14 * Math.sin(angle) * i : 56
            path([[x, h], [x - 22, h + 36], [x, 196], [x + 22, h + 36]], white, ink, 2)
            path([[x, 196], [x + 22, h + 36], [x - 6, h + 44]], i ? graphite : yellow)
            path([[x, h], [x - 6, h + 44], [x - 22, h + 36]], '', ink)
        }
    }
}
