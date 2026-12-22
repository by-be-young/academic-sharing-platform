<script setup lang="ts">
/**
 * 首页测绘地形画布：基于 YHMX 等值线追踪算法与共用画布基座绘制学科聚落等高线，
 * 提供 3 组可切换测绘预设与最高点准星，仅作视觉与空间隐喻，不替代真实检索数据。
 */
import { computed, ref, watch } from 'vue'
import { useCanvasSurface, type CanvasPalette } from '@/composables/useCanvasSurface'
import {
    TERRAIN_PRESETS,
    buildTerrainModel,
    findTerrainSummit,
    traceContours,
} from '@/lib/contours'

const canvasRef = ref<HTMLCanvasElement | null>(null)
const activeIndex = ref(0)
const activePreset = computed(() => TERRAIN_PRESETS[activeIndex.value] ?? TERRAIN_PRESETS[0])

function drawTerrain(
    ctx: CanvasRenderingContext2D,
    width: number,
    height: number,
    palette: CanvasPalette,
): void {
    const preset = activePreset.value
    const model = buildTerrainModel(preset, 64)
    const levels = traceContours(model, 16)
    const summit = findTerrainSummit(model)

    ctx.clearRect(0, 0, width, height)
    ctx.fillStyle = palette.panel
    ctx.fillRect(0, 0, width, height)

    const padX = 24
    const padY = 20
    const plotW = Math.max(40, width - padX * 2)
    const plotH = Math.max(40, height - padY * 2)

    const mapX = (nx: number) => padX + ((nx + 1) * 0.5) * plotW
    const mapY = (ny: number) => padY + ((ny + 1) * 0.5) * plotH

    // 测绘基准点阵
    ctx.fillStyle = palette.line
    const step = 28
    for (let x = padX; x <= width - padX; x += step) {
        for (let y = padY; y <= height - padY; y += step) {
            ctx.fillRect(x - 0.75, y - 0.75, 1.5, 1.5)
        }
    }

    // 等高线层级（每 5 层加粗，第 9 层用信号黄高亮）
    levels.forEach((level, idx) => {
        const isMajor = (idx + 1) % 5 === 0
        const isHighlight = idx === 8
        ctx.save()
        ctx.globalAlpha = isHighlight ? 0.95 : isMajor ? 0.72 : 0.34
        ctx.strokeStyle = isHighlight ? palette.signal : palette.ink
        ctx.lineWidth = isHighlight ? 1.8 : isMajor ? 1.35 : 0.85
        ctx.beginPath()
        for (const path of level.paths) {
            if (path.length < 2) continue
            ctx.moveTo(mapX(path[0][0]), mapY(path[0][1]))
            for (let i = 1; i < path.length; i++) {
                ctx.lineTo(mapX(path[i][0]), mapY(path[i][1]))
            }
        }
        ctx.stroke()
        ctx.restore()
    })

    // 最高峰准星坐标
    const sx = mapX(summit[0])
    const sy = mapY(summit[1])
    ctx.strokeStyle = palette.lineStrong
    ctx.lineWidth = 1
    ctx.beginPath()
    ctx.moveTo(sx - 10, sy)
    ctx.lineTo(sx + 10, sy)
    ctx.moveTo(sx, sy - 10)
    ctx.lineTo(sx, sy + 10)
    ctx.stroke()

    ctx.fillStyle = palette.signal
    ctx.fillRect(sx - 3, sy - 3, 6, 6)
}

const { requestDraw } = useCanvasSurface(canvasRef, { onDraw: drawTerrain })

watch(activeIndex, () => requestDraw())
</script>

<template>
    <div class="terrain-surface" aria-label="测绘等高线视觉层">
        <div class="terrain-surface-head">
            <div>
                <span class="eyebrow">{{ activePreset.code }} / {{ activePreset.en }}</span>
                <strong>{{ activePreset.label }} · 程序化等值线</strong>
            </div>
            <div class="pill-tabs" role="tablist" aria-label="切换测绘视图">
                <button
                    v-for="(preset, idx) in TERRAIN_PRESETS"
                    :key="preset.id"
                    type="button"
                    role="tab"
                    :aria-selected="activeIndex === idx"
                    :class="{ 'is-active': activeIndex === idx }"
                    @click="activeIndex = idx"
                >
                    {{ preset.label }}
                </button>
            </div>
        </div>
        <div class="terrain-canvas-frame">
            <canvas ref="canvasRef" class="terrain-canvas" aria-hidden="true" />
            <div class="terrain-hud mono" aria-hidden="true">
                <span>TRACE / 16 LEVELS</span>
                <span>ISOLINE FIELD · MIT</span>
            </div>
        </div>
    </div>
</template>
