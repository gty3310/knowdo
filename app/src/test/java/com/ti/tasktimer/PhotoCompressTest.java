package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

/** issue #25：压缩纯计算口径——采样率（2 的幂、解码后长边 ≥1600 且尽量小）、
 *  等比缩放（长边 ≤1600、短图不放大）、质量阶梯终止。 */
public class PhotoCompressTest {

    @Test public void sampleSizeSmallImageIsOne() {
        assertEquals(1, PhotoCompress.sampleSize(800, 600, 1600));
        assertEquals(1, PhotoCompress.sampleSize(1600, 1200, 1600));
    }

    @Test public void sampleSizePicksLargestPowerKeepingLongEdgeAboveTarget() {
        // 4032 长边：/2=2016 ≥1600 可取，/4=1008 <1600 不可取 → 2
        assertEquals(2, PhotoCompress.sampleSize(4032, 3024, 1600));
        // 8000 长边：/4=2000 ≥1600，/8=1000 <1600 → 4
        assertEquals(4, PhotoCompress.sampleSize(8000, 6000, 1600));
        // 恰好 3200：/2=1600 ≥1600 → 2
        assertEquals(2, PhotoCompress.sampleSize(3200, 2400, 1600));
        // 竖图同样按长边
        assertEquals(2, PhotoCompress.sampleSize(3024, 4032, 1600));
    }

    @Test public void scaledSizeCapsLongEdge() {
        int[] s = PhotoCompress.scaledSize(4000, 3000, 1600);
        assertEquals(1600, s[0]);
        assertEquals(1200, s[1]);
        int[] v = PhotoCompress.scaledSize(3000, 4000, 1600);
        assertEquals(1200, v[0]);
        assertEquals(1600, v[1]);
    }

    @Test public void scaledSizeNeverUpscales() {
        int[] s = PhotoCompress.scaledSize(800, 600, 1600);
        assertEquals(800, s[0]);
        assertEquals(600, s[1]);
    }

    @Test public void scaledSizeRoundsAndKeepsAtLeastOne() {
        int[] s = PhotoCompress.scaledSize(3333, 1000, 1600);
        assertEquals(1600, s[0]);
        assertEquals(480, s[1]);   // 1000*1600/3333=480.05 → 480
        int[] thin = PhotoCompress.scaledSize(10000, 3, 1600);
        assertEquals(1600, thin[0]);
        assertEquals(1, thin[1]);  // 极薄图短边不为 0
    }

    @Test public void qualityLadderWalksDownAndEnds() {
        assertEquals(85, PhotoCompress.QUALITY_LADDER[0]);
        int q = 85;
        int steps = 0;
        while (true) {
            int next = PhotoCompress.nextQuality(q);
            if (next == -1) break;
            assertTrue(next < q);
            q = next;
            steps++;
            assertTrue(steps < 20);
        }
        assertEquals(60, q);   // 阶梯终点 60（设计稿 3.4.2）
    }

    @Test public void sha256KnownVector() {
        // "abc" 的 sha-256 标准向量
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                PhotoCompress.sha256Hex("abc".getBytes()));
    }
}
