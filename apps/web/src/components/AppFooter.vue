<script setup lang="ts">
import { RouterLink } from 'vue-router'

const year = new Date().getUTCFullYear()

const navLinks = [
    { to: '/search', label: '成果检索' },
    { to: '/scholars', label: '学者检索' },
    { to: '/stats', label: '统计分析' },
    { to: '/claim', label: '门户认领' },
]

const dataSources = [
    'OpenAlex（开放数据）',
    'DBLP（开放数据）',
    '国家自然科学基金公开项目',
    '知识产权公开信息',
]

const compliance = [
    '遵守 robots.txt 与站点条款',
    '单域名限速 ≤ 1 req/s',
    '不采集个人隐私字段',
    '不采集收费数据库',
]
</script>

<template>
    <footer class="footer">
        <div class="wrap">
            <div class="footer-grid">
                <div>
                    <h3>About / 关于</h3>
                    <p class="footer-note">
                        格物志（SCHOLARIS）按学科领域分类管理学术成果，为认证通过的科研从业人员建立个人门户，
                        并提供检索与统计分析能力。演示数据来自公开数据集与模拟数据生成工具。
                    </p>
                </div>

                <div>
                    <h3>Navigation / 导航</h3>
                    <ul>
                        <li v-for="link in navLinks" :key="link.to">
                            <RouterLink :to="link.to">{{ link.label }}</RouterLink>
                        </li>
                    </ul>
                </div>

                <div>
                    <h3>Data Sources / 数据源</h3>
                    <ul>
                        <li v-for="item in dataSources" :key="item">{{ item }}</li>
                    </ul>
                </div>

                <div>
                    <h3>Compliance / 合规</h3>
                    <ul>
                        <li v-for="item in compliance" :key="item">{{ item }}</li>
                    </ul>
                </div>
            </div>

            <div class="footer-bottom">
                <span>格物志 SCHOLARIS · 学术成果分享平台 · v0.1</span>
                <span>构建年份 {{ year }}</span>
                <span>所有时间字段以 UTC 存储、ISO-8601 传输</span>
            </div>
        </div>
    </footer>
</template>
