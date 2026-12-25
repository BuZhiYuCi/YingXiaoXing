package com.wangshaojie.libretv;

import androidx.media3.exoplayer.hls.playlist.*;
import androidx.media3.exoplayer.upstream.ParsingLoadable.Parser;
import java.io.*;
import java.nio.charset.StandardCharsets;

@androidx.media3.common.util.UnstableApi
final class CueParser implements HlsPlaylistParserFactory {
    private final DefaultHlsPlaylistParserFactory base=new DefaultHlsPlaylistParserFactory();
    public Parser<HlsPlaylist> createPlaylistParser(){return wrap(base.createPlaylistParser());}
    public Parser<HlsPlaylist> createPlaylistParser(HlsMultivariantPlaylist master,HlsMediaPlaylist previous){
        return wrap(base.createPlaylistParser(master,previous));
    }
    private Parser<HlsPlaylist> wrap(Parser<HlsPlaylist> next){
        return (uri,in)->{
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[8192];
            for(int n;(n=in.read(buf))!=-1;){
                out.write(buf,0,n);
                if(out.size()>2097152)return next.parse(uri,new SequenceInputStream(new ByteArrayInputStream(out.toByteArray()),in));
            }
            byte[] original=out.toByteArray();
            String raw=new String(original,StandardCharsets.UTF_8),fixed=Rules.clean(raw);
            if(!raw.equals(fixed)){
                try{return next.parse(uri,new ByteArrayInputStream(fixed.getBytes(StandardCharsets.UTF_8)));}
                catch(IOException|RuntimeException ignored){ /* 清理后解析失败，交回原版。 */ }
            }
            return next.parse(uri,new ByteArrayInputStream(original));
        };
    }
}
