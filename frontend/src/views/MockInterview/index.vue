<script setup>
/**
 * 技术赛道选择页：只展示综合赛道首条 AI 引导语 + 前端/后端入口。
 * 完整聊天记录在首页综合对话与「历史记录 / 面试回顾」中查看。
 */
import User from '@/components/User.vue'
import router from '@/router'
import { useChatStore } from '@/stores/modules/chat'
import { computed } from 'vue'

const chatStore = useChatStore()

/** 仅首屏引导语，不随 talkingList 后续轮次变化 */
const GENERAL_GREETING_FALLBACK =
  '欢迎来到您的模拟面试环节。我已经准备好了。为了定制技术问题，请从下面的选项中选择您喜欢的方向。'

const greetingText = computed(() => {
  const first = chatStore.talkingList[0]?.messages?.[0]
  if (first?.role === 'ai' && String(first.text ?? '').trim()) {
    return String(first.text).trim()
  }
  return GENERAL_GREETING_FALLBACK
})

const selectHtml = () => {
  router.push('/aigo-mock')
}
const selectJava = () => {
  router.push('/llm-mock')
}
</script>

<template>
  <div>
    <div class="trackSelection">
      <div class="chatHeader">
        <div class="user">
          <User class="userComponent" />
        </div>
      </div>
      <div class="chatArea">
        <h1>技术赛道选择</h1>

        <div class="track-greeting">
          <div class="ai-talking">
            <div class="talking-icon"><img src="/src/assets/ai-talking-logo.png" alt="" /></div>
            <span class="talking-name">AI面试官</span>
            <div class="content">
              <p>{{ greetingText }}</p>
            </div>
          </div>
        </div>
      </div>
      <!-- 原输入区（textarea / 语音 / 发送 / ASR / TTS）已迁至首页 HomeAIMock.vue，此处仅保留赛道入口 -->
      <div class="sendMessage sendMessage--routes-only">
        <div class="direction">
          <button type="button" class="button" @click="selectJava">
            <span>大模型应用开发</span>
          </button>
          <button type="button" class="button" @click="selectHtml">
            <span>算法与数据结构</span>
          </button>
        </div>
      </div>
      <div class="footer">
        <span>AI可能会产生误差,请核实重要信息。</span>
      </div>
    </div>
  </div>
</template>
<style lang="less" scoped>
* {
  box-sizing: border-box;
  margin: 0;
  padding: 0;
}

.chatHeader {
  width: 100%;
  height: 60px;
  // background-color: #683f70;
}
.user {
  position: relative;
  .userComponent {
    position: absolute;
    right: 50px;
    top: 10px;
    z-index: 100;
  }
}
.chatArea {
  width: 100%;
  min-height: 200px;
  height: auto;
  // background-color: #bbaddc;
  h1 {
    margin-left: 50px;
  }

  .track-greeting {
    width: 100%;
    min-height: 120px;
    padding: 0 0 8px;
    .ai-talking {
      display: flex;
      width: 100%;
      .talking-icon img {
        margin-top: 10px;
        margin-left: 20px;
        width: 40px;
        height: 40px;
        border-radius: 10px;
      }
      .talking-name {
        margin-left: 20px;
        margin-top: 10px;
      }
      .content {
        padding: 6px 12px;
        margin-top: 40px;
        margin-left: -60px;
        max-width: 600px;
        min-height: 0;
        border-bottom-left-radius: 10px;
        border-bottom-right-radius: 10px;
        border-top-right-radius: 10px;
        background-color: rgba(241, 245, 249);
        p {
          margin: 0;
          line-height: 1.5;
          font-size: 16px;
          color: #000;
        }
      }
    }
  }
}
.sendMessage {
  width: 100%;
  min-height: 56px;
  background-color: #fff;
  &.sendMessage--routes-only {
    height: auto;
    padding-bottom: 8px;
    margin-top: 150px;
  }
  .direction {
    display: flex;
    width: 100%;
    height: 50px;
    .button {
      display: flex;
      justify-content: center;
      align-items: center;
      position: relative;
      width: 120px;
      height: 40px;
      border: 1px solid gainsboro;
      border-radius: 20px;
      margin-right: 20px;
      background-color: #fff;
      cursor: pointer;

      span {
        font-size: 12px;
      }
    }
    .button:hover {
      background-color: rgba(241, 245, 249);
    }
  }
}

.footer {
  display: flex;
  justify-content: center;
  align-items: center;
  width: 100%;
  height: 50px;
  span {
    color: gainsboro;
    font-size: 12px;
  }
}
</style>
