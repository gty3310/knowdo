package com.ti.tasktimer;

/** 通话里的语音那一头：ElevenLabs（{@link CallVoiceEleven}）或手机自带识别和朗读（{@link CallVoicePhone}）。 */
interface CallVoice {

    /** 回调一律在主线程。 */
    interface Listener {
        void onLive();
        void onLine(boolean me, String text);
        /** 连不上或中途断了；why 只用来记录。wasLive＝断之前接通过没有。 */
        void onDown(String why, boolean wasLive);
    }

    void start();

    /** 挂断：停麦、停声音。可重复调。 */
    void stop();
}
