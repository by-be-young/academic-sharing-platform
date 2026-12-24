/**
 * 等高线追踪与程序化测绘地形生成模块。
 *
 * 版权与许可声明：
 * 本文件的等值线网格插值（traceContours）与程序化双线性噪点场（buildTerrainModel）
 * 借鉴并移植自开源项目 YHMX (https://github.com/Yhmx6/YHMX) 的 `src/altitude.js`
 * 与 `src/natural.js`，遵循 MIT License：
 *
 *   Copyright (c) 2026 YHMX
 *   Permission is hereby granted, free of charge, to any person obtaining a copy
 *   of this software and associated documentation files (the "Software"), to deal
 *   in the Software without restriction, including without limitation the rights
 *   to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 *   copies of the Software, and to permit persons to whom the Software is
 *   furnished to do so, subject to the following conditions:
 *   The above copyright notice and this permission notice shall be included in all
 *   copies or substantial portions of the Software.
 */

export interface ContourLevel {
    /** 归一化高程值 (0, 1] */
    elevation: number
    /** 闭合或开放折线点集，坐标归一化到 [-1, 1] */
    paths: Array<Array<[number, number]>>
}

export interface TerrainModel {
    resolution: number
    heights: Float32Array
    levels: Map<number, ContourLevel[]>
}

export interface TerrainPreset {
    id: string
    code: string
    label: string
    en: string
    seed: number
    /** [cx, cz, rx, rz, amplitude] */
    peaks: ReadonlyArray<readonly [number, number, number, number, number]>
}

/** 格物志测绘地形预设：对应知识图谱、学科聚落与引用高地，不含任何 YHMX 虚构地景名称 */
export const TERRAIN_PRESETS: readonly TerrainPreset[] = [
    {
        id: 'clusters',
        code: 'SURVEY-01',
        label: '学科聚落',
        en: 'DISCIPLINE CLUSTERS',
        seed: 6127,
        peaks: [
            [-0.45, -0.32, 0.36, 0.28, 0.82],
            [0.24, -0.24, 0.29, 0.42, 0.76],
            [0.62, 0.14, 0.24, 0.46, 0.72],
            [-0.18, 0.34, 0.44, 0.26, 0.64],
            [-0.62, 0.48, 0.34, 0.24, 0.48],
            [0.28, 0.56, 0.32, 0.22, 0.42],
        ],
    },
    {
        id: 'watershed',
        code: 'SURVEY-02',
        label: '知识流域',
        en: 'KNOWLEDGE WATERSHED',
        seed: 1533,
        peaks: [
            [-0.58, -0.38, 0.3, 0.48, 0.74],
            [0.16, -0.44, 0.58, 0.24, 0.58],
            [0.72, -0.26, 0.22, 0.42, 0.64],
            [0.38, 0.08, 0.3, 0.34, 0.75],
            [0.6, 0.58, 0.26, 0.38, 0.62],
            [-0.68, 0.52, 0.28, 0.32, 0.46],
        ],
    },
    {
        id: 'mesa',
        code: 'SURVEY-03',
        label: '索引台地',
        en: 'INDEX PLATEAU',
        seed: 7162,
        peaks: [
            [0.38, 0.16, 0.28, 0.58, 0.86],
            [-0.4, -0.36, 0.4, 0.32, 0.96],
            [0.26, -0.34, 0.48, 0.24, 0.7],
            [-0.22, 0.6, 0.56, 0.22, 0.72],
            [-0.52, 0.18, 0.3, 0.2, 0.4],
        ],
    },
]

function clamp(value: number, min: number, max: number): number {
    return Math.min(max, Math.max(min, value))
}

function smooth(t: number): number {
    return t * t * (3 - 2 * t)
}

function mix(a: number, b: number, t: number): number {
    return a + (b - a) * t
}

function createNoise2D(seed: number): (x: number, z: number) => number {
    const lattice = new Float32Array(65 * 65)
    let state = seed >>> 0
    for (let i = 0; i < lattice.length; i++) {
        state = (Math.imul(1664525, state) + 1013904223) >>> 0
        lattice[i] = state / 4294967296 - 0.5
    }
    return (x: number, z: number): number => {
        const a = Math.floor(x)
        const b = Math.floor(z)
        const tx = smooth(x - a)
        const tz = smooth(z - b)
        const idx = (a & 63) + (b & 63) * 65
        return mix(mix(lattice[idx], lattice[idx + 1], tx), mix(lattice[idx + 65], lattice[idx + 66], tx), tz)
    }
}

const modelCache = new Map<string, TerrainModel>()

/** 构建并缓存指定预设的程序化高程网格 */
export function buildTerrainModel(preset: TerrainPreset, resolution = 64): TerrainModel {
    const cacheKey = `${preset.id}:${resolution}`
    const cached = modelCache.get(cacheKey)
    if (cached) return cached

    const stride = resolution + 1
    const noise = createNoise2D(preset.seed)
    const heights = new Float32Array(stride * stride)

    for (let j = 0, k = 0; j <= resolution; j++) {
        for (let i = 0; i <= resolution; i++) {
            const x = (i * 2) / resolution - 1
            const z = (j * 2) / resolution - 1
            const u = x + 0.16 * noise(8 + z * 4, x * 3) + 0.05 * noise(x * 9, z * 7)
            const v = z + 0.18 * noise(6 + x * 4, z * 2) + 0.06 * noise(x * 6, z * 6)
            let h = 0
            for (const [cx, cz, rx, rz, amp] of preset.peaks) {
                const dx = (u - cx) / rx
                const dz = (v - cz) / rz
                h += amp * Math.exp(-(dx * dx + dz * dz))
            }
            heights[k++] = clamp(h / 1.15, 0.01, 0.99)
        }
    }

    const model: TerrainModel = { resolution, heights, levels: new Map() }
    modelCache.set(cacheKey, model)
    return model
}

/**
 * 等值线网格插值追踪（Marching Squares 鞍点消歧，沿格边编号拼接开放路径或闭环）。
 */
export function traceContours(model: TerrainModel, count = 16): ContourLevel[] {
    const cached = model.levels.get(count)
    if (cached) return cached

    const { resolution, heights } = model
    const stride = resolution + 1
    const levels: ContourLevel[] = []

    for (let j = 1; j <= count; j++) {
        const h = j / (count + 1)
        const segments = new Map<number, number[]>()

        const link = (a: number, b: number): void => {
            if (!segments.has(a)) segments.set(a, [])
            if (!segments.has(b)) segments.set(b, [])
            segments.get(a)!.push(b)
            segments.get(b)!.push(a)
        }

        for (let row = 0; row < resolution; row++) {
            for (let col = 0; col < resolution; col++) {
                const i = row * stride + col
                const a = heights[i]
                const b = heights[i + 1]
                const c = heights[i + stride + 1]
                const d = heights[i + stride]
                const aa = a > h
                const bb = b > h
                const cc = c > h
                const dd = d > h
                if (aa === bb && bb === cc && cc === dd) continue

                const t = i * 2
                const r = t + 3
                const s = t + 2 * stride
                const l = t + 1
                if (aa !== bb && bb !== cc && cc !== dd) {
                    if (((a + b + c + d) * 0.25 > h) === aa) {
                        link(t, r)
                        link(s, l)
                    } else {
                        link(t, l)
                        link(r, s)
                    }
                } else {
                    let first: number | undefined
                    if (aa !== bb) first = t
                    if (bb !== cc) {
                        if (first === undefined) first = r
                        else {
                            link(t, r)
                            continue
                        }
                    }
                    if (cc !== dd) {
                        if (first === undefined) first = s
                        else {
                            link(first, s)
                            continue
                        }
                    }
                    if (aa !== dd && first !== undefined) link(first, l)
                }
            }
        }

        const point = (id: number): [number, number] => {
            const k = id >>> 1
            const vertical = (id & 1) === 1
            const next = k + (vertical ? stride : 1)
            const denom = heights[next] - heights[k]
            const t = denom === 0 ? 0.5 : (h - heights[k]) / denom
            const px = ((k % stride) + (vertical ? 0 : t)) * (2 / resolution) - 1
            const py = (Math.floor(k / stride) + (vertical ? t : 0)) * (2 / resolution) - 1
            return [px, py]
        }

        const paths: Array<Array<[number, number]>> = []
        const walk = (from: number): void => {
            let current: number | undefined = from
            let last: number | null = null
            const path: Array<[number, number]> = []
            while (current !== undefined && segments.has(current)) {
                const neighbors: number[] = segments.get(current)!
                path.push(point(current))
                segments.delete(current)
                const prev: number | null = last
                last = current
                current = neighbors[0] === prev ? neighbors[1] : neighbors[0]
            }
            if (current === from && path.length > 0) {
                path.push(path[0])
            }
            if (path.length > 1) paths.push(path)
        }

        for (const [edgeId, nodes] of Array.from(segments.entries())) {
            if (nodes.length === 1 && segments.has(edgeId)) walk(edgeId)
        }
        while (segments.size > 0) {
            const firstKey = segments.keys().next().value
            if (firstKey === undefined) break
            walk(firstKey)
        }

        levels.push({ elevation: h, paths })
    }

    model.levels.set(count, levels)
    return levels
}

/** 从高程模型中提取最高点归一化坐标 [-1, 1] */
export function findTerrainSummit(model: TerrainModel): [number, number] {
    const { heights, resolution } = model
    const stride = resolution + 1
    let topIdx = 0
    for (let i = 1; i < heights.length; i++) {
        if (heights[i] > heights[topIdx]) topIdx = i
    }
    const x = topIdx % stride
    const z = Math.floor(topIdx / stride)
    return [(x * 2) / resolution - 1, (z * 2) / resolution - 1]
}
