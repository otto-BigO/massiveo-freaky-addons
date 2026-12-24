package com.otto.cellescanner;

import com.jcraft.jogg.Packet;
import com.jcraft.jogg.Page;
import com.jcraft.jogg.StreamState;
import com.jcraft.jogg.SyncState;
import com.jcraft.jorbis.Block;
import com.jcraft.jorbis.Comment;
import com.jcraft.jorbis.DspState;
import com.jcraft.jorbis.Info;

import java.io.IOException;
import java.io.InputStream;

/** How long a sound really is, found by the same code the game plays it with. By itself, in case a game does not have it. */
final class OggPlay {

    private OggPlay() {
    }

    /** -1 when it is longer than that. */
    static long samples(InputStream in, int channels, long most) throws IOException {
        SyncState sync = new SyncState();
        StreamState stream = new StreamState();
        Page page = new Page();
        Packet packet = new Packet();
        Info info = new Info();
        Comment words = new Comment();
        DspState dsp = new DspState();
        Block block = new Block(dsp);
        sync.init();
        info.init();
        words.init();
        long all = 0;
        int heads = 0;
        boolean started = false;
        while (true) {
            int at = sync.buffer(4096), n = in.read(sync.data, at, 4096);
            if (n <= 0) {
                break;
            }
            sync.wrote(n);
            while (sync.pageout(page) == 1) {
                if (!started) {
                    stream.init(page.serialno());
                    stream.reset();
                    started = true;
                }
                stream.pagein(page);
                for (int got = stream.packetout(packet); got != 0; got = stream.packetout(packet)) {
                    if (got < 0) {
                        throw new ThemeFile.Bad(Ogg.BROKEN);
                    }
                    if (heads < 3) {
                        if (info.synthesis_headerin(words, packet) < 0) {
                            throw new ThemeFile.Bad(Ogg.BROKEN);
                        }
                        if (++heads == 3) {
                            dsp.synthesis_init(info);
                            block.init(dsp);
                        }
                        continue;
                    }
                    if (block.synthesis(packet) == 0) {
                        dsp.synthesis_blockin(block);
                    }
                    float[][][] pcm = new float[1][][];
                    int[] index = new int[channels];
                    for (int s = dsp.synthesis_pcmout(pcm, index); s > 0; s = dsp.synthesis_pcmout(pcm, index)) {
                        all += s;
                        dsp.synthesis_read(s);
                    }
                    if (all > most) {
                        return -1;
                    }
                }
            }
        }
        return all;
    }
}
