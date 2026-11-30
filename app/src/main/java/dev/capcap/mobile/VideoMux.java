package dev.capcap.mobile;
import android.content.Context;
import android.net.Uri;
import android.media.*;
import java.io.*;
import java.nio.ByteBuffer;
final class VideoMux {
 static void replaceAudio(Context context,Uri video,Uri audio,Uri target)throws Exception{
 if(target.equals(video)||target.equals(audio))throw new IOException("Tệp xuất không được trùng tệp nguồn");
 File temp=File.createTempFile("video-",".mp4",context.getCacheDir());MediaExtractor ve=new MediaExtractor(),ae=new MediaExtractor();MediaMuxer mux=null;boolean success=false;
 try{
 ve.setDataSource(context,video,null);ae.setDataSource(context,audio,null);
 MediaFormat vf=select(ve,"video/"),af=select(ae,"audio/mp4a-latm");
 if(!vf.containsKey(MediaFormat.KEY_DURATION))throw new IOException("Không xác định được thời lượng video");
 long duration=vf.getLong(MediaFormat.KEY_DURATION);
 if(duration<=0)throw new IOException("Thời lượng video không hợp lệ");
 mux=new MediaMuxer(temp.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
 if(vf.containsKey(MediaFormat.KEY_ROTATION))mux.setOrientationHint(vf.getInteger(MediaFormat.KEY_ROTATION));
 int vt=mux.addTrack(vf),at=mux.addTrack(af);
 long videoFirst=ve.getSampleTime(),audioFirst=ae.getSampleTime();
 if(videoFirst<0||audioFirst<0)throw new IOException("Track video hoặc âm thanh rỗng");
 long timelineOrigin=Math.min(videoFirst,audioFirst);
 long videoEnd;
 try{videoEnd=Math.addExact(videoFirst,duration);}catch(ArithmeticException e){throw new IOException("Thời lượng video vượt giới hạn",e);}
 long timelineDuration=videoEnd-timelineOrigin;
 mux.start();
 copy(ve,mux,vt,Long.MAX_VALUE,timelineOrigin);copy(ae,mux,at,timelineDuration,timelineOrigin);mux.stop();mux.release();mux=null;
 if(!temp.isFile()||temp.length()==0)throw new IOException("Video sau khi trộn bị rỗng");
 try(InputStream in=new FileInputStream(temp);OutputStream out=context.getContentResolver().openOutputStream(target,"wt")){
  if(out==null)throw new IOException("Không mở được tệp xuất");
  byte[] b=new byte[65536];int n;long copied=0;
  while((n=in.read(b))!=-1){out.write(b,0,n);copied+=n;}
  out.flush();if(copied==0)throw new IOException("Tệp MP4 xuất ra bị rỗng");
 }
 success=true;
 }finally{
  try{ve.release();}finally{
   try{ae.release();}finally{
    try{if(mux!=null)mux.release();}finally{
     if(!temp.delete())android.util.Log.w("VideoMux","Không xóa được tệp tạm: "+temp.getName());
     if(!success)try{android.provider.DocumentsContract.deleteDocument(context.getContentResolver(),target);}catch(Exception ignored){}
    }
   }
  }
 }
 }
 static MediaFormat select(MediaExtractor e,String prefix)throws IOException{
 for(int i=0;i<e.getTrackCount();i++){MediaFormat f=e.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith(prefix)){e.selectTrack(i);return f;}}
 throw new IOException("Không tìm thấy track "+prefix+" (âm thanh cần AAC)");
 }
 static void copy(MediaExtractor e,MediaMuxer m,int track,long limit,long timelineOrigin)throws IOException{
 ByteBuffer buffer=ByteBuffer.allocateDirect(16*1024*1024);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();long first=e.getSampleTime();int written=0;if(first<0||timelineOrigin<0||first<timelineOrigin)throw new IOException("Mốc thời gian track không hợp lệ");
 while(e.getSampleTime()>=0){long time=e.getSampleTime()-timelineOrigin;if(time>=limit)break;if(android.os.Build.VERSION.SDK_INT>=28){long sampleSize=e.getSampleSize();if(sampleSize>64L*1024*1024)throw new IOException("Khung dữ liệu vượt 64 MB");if(sampleSize>buffer.capacity())buffer=ByteBuffer.allocateDirect((int)sampleSize);}buffer.clear();int size=e.readSampleData(buffer,0);if(size<0)throw new IOException("Không đọc được khung dữ liệu");if(size==0)throw new IOException("Khung dữ liệu rỗng");if(size>buffer.capacity())throw new IOException("Khung dữ liệu quá lớn");int flags=e.getSampleFlags();if(android.os.Build.VERSION.SDK_INT>=26&&(flags&MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME)!=0)throw new IOException("Không hỗ trợ khung dữ liệu phân mảnh");if((flags&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0)throw new IOException("Không hỗ trợ nội dung mã hóa");info.set(0,size,time,(flags&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);buffer.position(0);buffer.limit(size);m.writeSampleData(track,buffer,info);written++;e.advance();}
 if(written==0)throw new IOException("Track không có dữ liệu trong khoảng xuất");
 }
}
