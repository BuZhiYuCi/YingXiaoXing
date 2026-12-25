package com.wangshaojie.libretv;

import java.io.*;
import java.util.Locale;
import android.content.res.AssetManager;

/** Compact Unihan fallback, loaded on the suggestion worker, not at startup. */
final class Mandarin {
    private static volatile Mandarin shared;
    private final String[] words;
    private final char[] index=new char[0xa000-0x3400];
    private Mandarin(AssetManager assets)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(assets.open("mandarin.dat")))){
            words=new String[in.readUnsignedShort()];
            for(int n=0;n<words.length;n++)words[n]=in.readUTF();
            for(int n=0;n<index.length;n++)index[n]=in.readChar();
        }
    }
    static boolean matches(AssetManager assets,String title,String term){
        if(assets==null)return false;
        if(shared==null)synchronized(Mandarin.class){
            try{if(shared==null)shared=new Mandarin(assets);}catch(IOException e){return false;}
        }
        StringBuilder full=new StringBuilder(),shortName=new StringBuilder();
        String text=title.toLowerCase(Locale.ROOT);
        for(int n=0;n<text.length();n++){
            char c=text.charAt(n);
            if(c>=0x3400&&c<0xa000){
                String word=shared.words[shared.index[c-0x3400]];
                if(!word.isEmpty()){full.append(word);shortName.append(word.charAt(0));}
            }else if(c>='a'&&c<='z'||c>='0'&&c<='9'){
                full.append(c);shortName.append(c);
            }
        }
        return full.indexOf(term.replace("lv","lu").replace("nv","nu"))>=0||shortName.indexOf(term)>=0;
    }
}
