<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { PieChart, TrendCharts, HomeFilled } from '@element-plus/icons-vue'
// 引入刚才创建的配置文件和数据
import { menuData, type MenuItem } from './menuConfig'
import { useUserStore } from '@/stores/user'
import { canViewDashboard } from '@/utils/role'
import type { UserInfo } from '@/api/auth'

const route = useRoute()
const userStore = useUserStore()

// 当前高亮的菜单项：跟随路由变化，不再写死
const activeIndex = computed(() => route.path)

/**
 * 「数据概览」是经营看板，只有总经理、销售主管与管理员的菜单里出现；
 * 其他人菜单里只有「工作台」，避免点进去看到一个和自己无关的销售数据页。
 */
const showDashboard = computed(() => canViewDashboard(userStore.userInfo))

/**
 * 按角色过滤菜单。
 * <p>
 * 规则：`roles` 不填 = 所有人可见；填了就把当前角色不在名单里的项去掉。
 * 父级（含三层）在子项被清空后一并隐藏 —— 否则会出现「点开物流管理只有一个空目录」。
 */
function filterByRole(items: MenuItem[], user?: UserInfo | null): MenuItem[] {
  const role = user?.role ?? ''
  return items
    .map((item) => ({
      ...item,
      children: item.children ? filterByRole(item.children, user) : undefined
    }))
    .filter((item) => {
      if (item.roles && !item.roles.includes(role)) return false
      if (item.when && !item.when(user)) return false
      if (item.children && item.children.length === 0) return false
      return true
    })
}

const visibleMenu = computed(() => filterByRole(menuData, userStore.userInfo))
</script>

<template>
  <div class="sidebar">
    <!-- Logo 区域 -->
    <div class="logo">
      <el-icon :size="24"><PieChart /></el-icon>
      <span>手办管家</span>
    </div>

    <!-- 菜单区域 -->
    <el-menu
      :default-active="activeIndex"
      class="sidebar-menu"
      background-color="#001529"
      text-color="#bfcbd9"
      active-text-color="#409EFF"
      router
    >
      <!-- 1. 工作台（所有人的首页） -->
      <el-menu-item index="/home">
        <el-icon><HomeFilled /></el-icon>
        <span>工作台</span>
      </el-menu-item>

      <!-- 2. 数据概览（仅管理级 + 销售主管可见，且只有总经理/销售主管的首页是它） -->
      <el-menu-item v-if="showDashboard" index="/dashboard">
        <el-icon><TrendCharts /></el-icon>
        <span>数据概览</span>
      </el-menu-item>

      <!-- 3. 动态渲染其他菜单 -->
      <template v-for="item in visibleMenu" :key="item.index">
        <el-sub-menu :index="item.index">
          <template #title>
            <el-icon><component :is="item.icon" /></el-icon>
            <span>{{ item.title }}</span>
          </template>

          <!-- 递归渲染子菜单（支持三级） -->
          <template v-for="sub in item.children" :key="sub.index">
            <!-- 如果有 children，则是三级菜单的父级 -->
            <el-sub-menu v-if="sub.children" :index="sub.index">
              <template #title>{{ sub.title }}</template>
              <el-menu-item
                v-for="child in sub.children"
                :key="child.index"
                :index="child.index"
              >
                {{ child.title }}
              </el-menu-item>
            </el-sub-menu>

            <!-- 如果没有 children，则是普通的二级菜单项 -->
            <el-menu-item v-else :index="sub.index">
              {{ sub.title }}
            </el-menu-item>
          </template>
        </el-sub-menu>
      </template>
    </el-menu>
  </div>
</template>

<style scoped>
.sidebar {
  height: 100vh;
  background-color: #001529;
  display: flex;
  flex-direction: column;
  box-shadow: 2px 0 6px rgba(0, 21, 41, 0.35);
}

.logo {
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
  font-size: 18px;
  font-weight: bold;
  border-bottom: 1px solid #002140;
  background-color: #001529;
}

.logo .el-icon {
  margin-right: 8px;
  color: #409EFF;
}

.sidebar-menu {
  border-right: none;
  flex: 1;
  overflow-y: auto;
}
</style>
