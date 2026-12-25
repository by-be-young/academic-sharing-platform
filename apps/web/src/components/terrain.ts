/** 学科模型的正交投影。按观察方位从后向前画网格，再叠放场站和近景。
 * 坐标统一在 760 × 540 的图版内，便于和外层标尺对齐。 */
type Point = [number, number]
const tau = Math.PI * 2
const clamp = (t: number) => Math.max(0, Math.min(1, t))

// 连续噪声叠加出不同尺度的山脊，同一场景在旋转与缩放时保持地貌不变。
function noise(x: number, y: number) {
    const xi = Math.floor(x), yi = Math.floor(y)
    const seed = (a: number, b: number) => {
        const value = Math.sin(a * 127.1 + b * 311.7) * 43758.5453
        return value - Math.floor(value)
    }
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

export function drawTerrain(canvas: HTMLCanvasElement, scene: number, angle: number, moving: boolean) {
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    const c = ctx
    const palette = getComputedStyle(canvas)
    const color = (name: string) => palette.getPropertyValue('--asp-' + name).trim()
    const ink = color('model-ink'), white = color('model-white'), yellow = color('signal')
    const graphite = color('model-steel')
    const scale = canvas.width / 760
    c.setTransform(scale, 0, 0, scale, 0, 0)
    c.clearRect(0, 0, 760, 540)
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
        for (let i = 1; i < rim.length; i++) {
            const top = rim[i]!
            path([top, edge(i / 60 - 1, -18)], '', ink, i % 5 ? .42 : 1)
        }
        for (let i = 0; i < 3; i++) strip(-3 - 5 * i, .7, ink)
        if (!side) strip(-23, 3, yellow)
    }

    // 高度场只在切换学科和操作视角时重绘。拖动时降低采样密度。
    const n = moving ? 44 : 128
    const coord = (i: number, direction: number) => (2 * i / n - 1) * direction
    const grid = Array.from({ length: n + 1 }, (_, i) => {
        const x = coord(i, sx)
        return Array.from({ length: n + 1 }, (_, j) => {
            const y = coord(j, sy), z = altitude(x, y, scene)
            return { p: project(x, y, z), z }
        })
    })
    // 从模型墨色到纸白插值，光照与全局主题分开，暗底也能识别地形。
    const tones = Array.from({ length: 32 }, (_, i) =>
        'color-mix(in srgb, ' + white + ' ' + (8 + i * 2.9) + '%, ' + ink + ')')
    for (let i = 0; i < n; i++) {
        const a = grid[i]!, b = grid[i + 1]!
        for (let j = 0; j < n; j++) {
            const p = a[j]!, q = b[j]!, r = b[j + 1]!, s = a[j + 1]!
            const dx = (q.z - p.z + r.z - s.z) * n / 880
            const dy = (s.z - p.z + r.z - q.z) * n / 880
            const tone = clamp(.80 + .35 * (dx * sx * cos - dy * sy * sin) - .27 * (Math.abs(dx) + Math.abs(dy)))
            const fill = tones[Math.round(tone * 31)]!
            path([p.p, q.p, r.p, s.p], fill, fill, .85)
            // 沿四边插值求等高线交点，避免整格画线产生锯齿。
            if (moving) continue
            const low = Math.min(p.z, q.z, r.z, s.z), high = Math.max(p.z, q.z, r.z, s.z)
            for (let z = Math.ceil(low / 12) * 12; z < high; z += 12) {
                const line: Point[] = []
                const loop = [p, q, r, s, p]
                for (let k = 0; k < 4; k++) {
                    const from = loop[k]!, to = loop[k + 1]!
                    if ((from.z > z) === (to.z > z)) continue
                    const ratio = (z - from.z) / (to.z - from.z)
                    line.push([from.p[0] + (to.p[0] - from.p[0]) * ratio, from.p[1] + (to.p[1] - from.p[1]) * ratio])
                }
                if (line.length === 2) path(line, '', graphite, .5)
            }
        }
    }
    // 林木按固定地表坐标布置，山顶留出观测台，前排避让建筑。
    for (let i = 1; i < 440; i++) {
        const x = Math.sin(i * 332) * .97, y = Math.cos(i * 113) * .97
        if (Math.hypot(x, y) < .56 || noise(x * 4, y * 4) < .45) continue
        const [u, v] = project(x, y, altitude(x, y, scene))
        const h = 5 + i % 14
        path([[u + 1, v], [u - h * .75, v + 1], [u, v - 2]], graphite, '')
        path([[u - h * .17, v], [u, v - h], [u + h * .17, v]], ink, '')
    }
    // 分层圆形地基、环形检修栏杆和随视角转动的刻度。
    function drum(y: number, radius: number, height: number, fill: string) {
        ellipse(380, y + height, radius, radius * .39, fill)
        c.fillStyle = fill
        c.fillRect(380 - radius, y, radius * 2, height)
        for (let i = 0; i <= 80; i++) {
            const t = i * Math.PI / 80
            const x = 380 + radius * Math.cos(t), v = y + radius * Math.sin(t) * .39
            path([[x, v], [x, v + height]], '', ink, i < 25 ? 1.8 : i % 4 ? .28 : 1)
        }
        ellipse(380, y, radius, radius * .39, white, ink, 1.5)
    }
    drum(223, 84, 14, white)
    drum(209, 66, 14, yellow)
    for (let i = 0; i < 44; i++) {
        const t = i * tau / 44 + angle
        const x = 380 + 83 * Math.cos(t), y = 223 + 32 * Math.sin(t)
        path([[x, y], [x, y - 7]], '', ink, 1)
    }
    ellipse(380, 216, 83, 32, '')
    drum(186, 48, 23, graphite)
    if (scene === 0) {
        // 抛物面天线由同心环和径向肋条组成，馈源三脚架跟随方位转动。
        path([[348, 186], [365, 130], [394, 130], [412, 186], [388, 191], [379, 153], [370, 191]], white, ink, 2)
        path([[388, 191], [379, 153], [386, 142], [400, 188]], graphite)
        ellipse(380, 145, 17, 16, yellow, ink, 2)
        c.save()
        c.translate(380, 108)
        c.rotate(-.5 * Math.cos(angle - .55))
        const depth = 17 + 15 * (1 + Math.sin(angle - .55))
        c.translate(0, 34 - depth)
        for (let i = 0; i <= 16; i++) {
            const r = .12 + .88 * i / 16
            ellipse(0, (1 - r * r) * 42, r * 97, r * depth, i % 3 ? white : graphite, ink, .8)
        }
        ellipse(0, 0, 97, depth, white, ink, 2)
        for (let i = 1; i <= 7; i++) ellipse(0, 0, 12 * i, depth * i / 8, '', graphite, .6)
        for (let i = 0; i < 40; i++) {
            const t = i * tau / 40
            path([[0, 0], [97 * Math.cos(t), depth * Math.sin(t)]], '', graphite, .7)
        }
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
