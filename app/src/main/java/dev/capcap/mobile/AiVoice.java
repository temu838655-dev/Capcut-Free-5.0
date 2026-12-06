package dev.capcap.mobile;
import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;
final class AiVoice {
 static final int RATE=24000;
 static void render(Context context,Uri uri,String key,String voice,List<Srt.Cue> cues)throws Exception{
 render(context,uri,key,voice,cues,1.0);
 }
 static void render(Context context,Uri uri,String key,String voice,List<Srt.Cue> cues,double baseSpeed)throws Exception{
 renderWith(context,uri,cues,(text,speed)->speech(key,voice,text,speed),baseSpeed);
 }
 interface SpeechSource{byte[] synthesize(String text,double speed)throws Exception;}
 static void renderWith(Context context,Uri uri,List<Srt.Cue> cues,SpeechSource source)throws Exception{renderWith(context,uri,cues,source,1.0);}
 static void renderWith(Context context,Uri uri,List<Srt.Cue> cues,SpeechSource source,double baseSpeed)throws Exception{
  if(source==null)throw new IOException("Nguồn giọng đọc không hợp lệ");
  renderInternal(context,uri,cues,(cue,speed)->source.synthesize(cue.text,speed),baseSpeed);
 }
 interface SpeakerSpeechSource{byte[] synthesize(String text,double speed,String voice)throws Exception;}
 static void renderWithProfiles(Context context,Uri uri,List<Srt.Cue> cues,VoiceProfiles profiles,SpeakerSpeechSource source,double baseSpeed)throws Exception{
  if(profiles==null||source==null)throw new IOException("Thiếu cấu hình nhân vật hoặc nguồn giọng đọc");
  renderInternal(context,uri,cues,(cue,speed)->source.synthesize(cue.text,speed,profiles.voiceFor(cue)),baseSpeed);
 }
 static byte[] synthesizeCueToFit(SpeakerSpeechSource source,VoiceProfiles profiles,Srt.Cue cue,double baseSpeed)throws Exception{
  if(source==null||profiles==null||cue==null)throw new IOException("Thiếu dữ liệu phân vai");
  int capacity=(int)((cue.end-cue.start)*RATE/1000);
  return synthesizeToFit((text,speed)->source.synthesize(text,speed,profiles.voiceFor(cue)),cue.text,capacity,baseSpeed);
 }
 interface CueSpeechSource{byte[] synthesize(Srt.Cue cue,double speed)throws Exception;}
 static final long SLOT_GAP_MS=80,TAIL_MS=3000;
 static final double MAX_STRETCH=1.6;
 static void renderInternal(Context context,Uri uri,List<Srt.Cue> cues,CueSpeechSource source,double baseSpeed)throws Exception{renderInternal(context,uri,cues,source,baseSpeed,0L);}
 static long[] slotEnds(List<Srt.Cue> cues,long videoLimitMs){
 long[] slots=new long[cues.size()];
 for(int i=0;i<slots.length;i++){Srt.Cue c=cues.get(i);long limit=c.end;
  if(i+1<slots.length)limit=Math.max(c.end,cues.get(i+1).start-SLOT_GAP_MS);
  else if(videoLimitMs>0)limit=Math.max(c.end,Math.min(c.end+TAIL_MS,videoLimitMs));
  slots[i]=limit;}
 return slots;
 }
 static List<Srt.Cue> clampToVideo(List<Srt.Cue> cues,long videoLimitMs){
 if(videoLimitMs<=0)return cues;
 List<Srt.Cue> out=new ArrayList<>();
 for(Srt.Cue c:cues){long end=Math.min(c.end,videoLimitMs);if(end-c.start>=300)out.add(end==c.end?c:new Srt.Cue(c.start,end,c.text));}
 return out;
 }
 static void renderInternal(Context context,Uri uri,List<Srt.Cue> cues,CueSpeechSource source,double baseSpeed,long videoLimitMs)throws Exception{
 if(cues==null||cues.isEmpty()||source==null)throw new IOException("Chưa có phụ đề hợp lệ để tạo giọng");
 long end=0;for(Srt.Cue c:cues){if(c==null||c.start<0||c.end<=c.start||c.text==null||c.text.trim().isEmpty())throw new IOException("Cue phụ đề không hợp lệ");end=Math.max(end,c.end);}
 long[] slots=slotEnds(cues,videoLimitMs);for(long slot:slots)end=Math.max(end,slot);
 if(end>1800000||cues.size()>1000)throw new IOException("Tối đa 30 phút và 1000 câu");
 File temp=File.createTempFile("dub-",".wav",context.getCacheDir());boolean success=false,targetTouched=false;
 try{
 try(RandomAccessFile out=new RandomAccessFile(temp,"rw")){
 long samples=end*RATE/1000;out.writeBytes("RIFF");le(out,36+samples*2,4);out.writeBytes("WAVEfmt ");le(out,16,4);le(out,1,2);le(out,1,2);le(out,RATE,4);le(out,RATE*2,4);le(out,2,2);le(out,16,2);out.writeBytes("data");le(out,samples*2,4);out.setLength(44+samples*2);
 for(int index=0;index<cues.size();index++){Srt.Cue c=cues.get(index);long start=c.start*RATE/1000;int capacity=(int)((slots[index]-c.start)*RATE/1000);if(capacity<=0)throw new IOException("Cue quá ngắn để tạo âm thanh: "+Srt.format(c.start));byte[] pcm=synthesizeToFitStretching((text,speed)->source.synthesize(c,speed),c.text,capacity,baseSpeed);byte[] fitted=fit(pcm,capacity);out.seek(44+start*2);byte[] existing=new byte[fitted.length];out.readFully(existing);for(int i=0;i<fitted.length;i+=2){int x=(short)((existing[i]&255)|(existing[i+1]<<8));int y=(short)((fitted[i]&255)|(fitted[i+1]<<8));int mixed=mixSample(x,y);fitted[i]=(byte)mixed;fitted[i+1]=(byte)(mixed>>8);}out.seek(44+start*2);out.write(fitted);}
 }
 try(InputStream in=new FileInputStream(temp);OutputStream out=context.getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Không mở được tệp xuất");targetTouched=true;byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.flush();}success=true;
 }finally{if(!temp.delete())temp.deleteOnExit();if(!success&&targetTouched)try{android.provider.DocumentsContract.deleteDocument(context.getContentResolver(),uri);}catch(Exception ignored){}}
 }
 static byte[] synthesizeToFit(SpeechSource source,String text,int capacity)throws Exception{return synthesizeToFit(source,text,capacity,1.0);}
 static byte[] synthesizeToFit(SpeechSource source,String text,int capacity,double baseSpeed)throws Exception{
 if(source==null||text==null||text.trim().isEmpty()||capacity<=0||Double.isNaN(baseSpeed)||Double.isInfinite(baseSpeed)||baseSpeed<0.5||baseSpeed>2.0)throw new IOException("Dữ liệu tổng hợp giọng hoặc tốc độ không hợp lệ");
 double speed=baseSpeed;byte[] pcm=source.synthesize(text,speed);validatePcm(pcm);
 for(int attempt=0;pcm.length/2>capacity&&attempt<3;attempt++){
 double ratio=(double)(pcm.length/2)/capacity;double next=Math.min(2.0,Math.max(speed+0.1,speed*ratio*1.05));if(next<=speed)break;
 byte[] retry=source.synthesize(text,next);validatePcm(retry);speed=next;pcm=retry;
 }
 if(pcm.length/2>capacity)throw new IOException("Câu thoại vẫn dài hơn thời lượng phụ đề sau khi thử tăng tốc trong giới hạn an toàn. Hãy kéo dài cue hoặc rút gọn lời thoại.");
 return pcm;
 }
 static byte[] synthesizeToFitStretching(SpeechSource source,String text,int capacity,double baseSpeed)throws Exception{
 double speed=baseSpeed;byte[] pcm=source.synthesize(text,speed);validatePcm(pcm);
 if(capacity<=0||Double.isNaN(baseSpeed)||baseSpeed<0.5||baseSpeed>2.0)throw new IOException("Dữ liệu tổng hợp giọng hoặc tốc độ không hợp lệ");
 for(int attempt=0;pcm.length/2>capacity&&attempt<3;attempt++){
 double ratio=(double)(pcm.length/2)/capacity;double next=Math.min(2.0,Math.max(speed+0.1,speed*ratio*1.05));if(next<=speed)break;
 byte[] retry=source.synthesize(text,next);validatePcm(retry);speed=next;pcm=retry;
 }
 int n=pcm.length/2;if(n<=capacity)return pcm;
 double need=(double)n/capacity;
 if(need>MAX_STRETCH)throw new IOException(String.format(java.util.Locale.US,"Câu thoại dài gấp %.1f lần thời lượng cho phép dù đã đọc nhanh nhất. Hãy kéo dài cue hoặc rút gọn lời thoại.",need));
 short[] samples=new short[n];for(int i=0;i<n;i++)samples[i]=(short)((pcm[2*i]&255)|(pcm[2*i+1]<<8));
 short[] fitted=TimeStretch.compress(samples,capacity,RATE);
 byte[] out=new byte[fitted.length*2];for(int i=0;i<fitted.length;i++){out[2*i]=(byte)fitted[i];out[2*i+1]=(byte)(fitted[i]>>8);}
 return out;
 }
 static void validatePcm(byte[] pcm)throws IOException{if(pcm==null||pcm.length==0||(pcm.length&1)!=0)throw new IOException("TTS trả về dữ liệu PCM không hợp lệ");}
 static int mixSample(int first,int second){
  long sum=(long)first+second;long magnitude=Math.abs(sum);long threshold=24576L;long headroom=8191L;
  if(magnitude<=threshold)return (int)sum;
  long compressed=threshold+(headroom*(magnitude-threshold))/(magnitude-threshold+headroom);
  int limited=(int)Math.min(32767L,compressed);return sum<0?-limited:limited;
 }
 static byte[] fit(byte[] pcm,int capacity)throws IOException{
 validatePcm(pcm);
 if(capacity<=0)throw new IOException("Thời lượng phụ đề không hợp lệ");
 int n=pcm.length/2;if(n>capacity)throw new IOException("Câu thoại vẫn dài hơn thời lượng phụ đề sau khi tăng tốc. Hãy kéo dài cue hoặc rút gọn lời thoại.");return pcm;
 }
 static void le(RandomAccessFile out,long value,int bytes)throws IOException{for(int i=0;i<bytes;i++)out.write((int)(value>>(8*i))&255);}
 static byte[] speech(String key,String voice,String text)throws Exception{return speech(key,voice,text,1.0);}
 static byte[] speech(String key,String voice,String text,double speed)throws Exception{
 HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.openai.com/v1/audio/speech").openConnection();
 try{c.setConnectTimeout(20000);c.setReadTimeout(120000);c.setInstanceFollowRedirects(false);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Authorization","Bearer "+key);c.setRequestProperty("Content-Type","application/json");
 String[] profile=voice.split(":",2);String accent=profile.length==2?profile[1]:"neutral";
 String regional="Speak natural native Vietnamese with clear tones.";
 if("north".equals(accent))regional="Speak native Northern Vietnamese, Hanoi accent.";
 else if("central".equals(accent))regional="Speak native Central Vietnamese, Hue accent, intelligible and natural.";
 else if("south".equals(accent))regional="Speak native Southern Vietnamese, Ho Chi Minh City accent.";
 JSONObject json=new JSONObject().put("model","gpt-4o-mini-tts").put("voice",profile[0]).put("input",text).put("instructions",regional+" Use conversational pacing, natural emotional prosody, appropriate pauses and emphasis. Infer subtle emotion from punctuation and meaning: questions sound curious, exclamations expressive, sad dialogue restrained, and neutral narration calm. Do not exaggerate or invent emotion. Read only the supplied text without adding or changing words. Avoid robotic delivery.").put("speed",speed).put("response_format","pcm");
 try(OutputStream out=c.getOutputStream()){out.write(json.toString().getBytes(StandardCharsets.UTF_8));}
 int status=c.getResponseCode();if(status!=200)throw new IOException("TTS HTTP "+status);
 ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>10000000)throw new IOException("Câu thoại quá dài");out.write(b,0,n);}}
 return out.toByteArray();
 }finally{c.disconnect();}
 }
}
