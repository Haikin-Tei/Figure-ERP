<script setup lang="ts">
import { appEnvLabel, envBadgeClass, showEnvBadge } from '@/utils/env'
</script>

<template>
  <span v-if="showEnvBadge" class="env-badge" :class="envBadgeClass">{{ appEnvLabel }}</span>
</template>

<style scoped>
.env-badge {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 10px;
  border-radius: 11px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  letter-spacing: 0.5px;
  color: #fff;
  white-space: nowrap;
  user-select: none;
}

.env-badge.is-test {
  background: #e6a23c;
}

.env-badge.is-prod {
  background: #f56c6c;
}
</style>
