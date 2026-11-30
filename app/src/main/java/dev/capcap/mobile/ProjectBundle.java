package dev.capcap.mobile;
import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.zip.*;
final class ProjectBundle {
 private static final int MAX_SUBTITLE_BYTES=1_500_000;
 private static final int MAX_PROFILE_BYTES=2_000_000;
 private static final long MAX_VIDEO_BYTES=4L*1024*1024*1024;
 static final class Imported {
  final File video;final String subtitles;final String voiceProfiles;
  Imported(File video,String subtitles,String voiceProfiles){this.video=video;this.subtitles=subtitles;this.voiceProfiles=voiceProfiles;}
 }
 static void write(Context c,Uri source,Uri target,String srt)throws IOException{write(c,source,target,srt,new VoiceProfiles().serialize());}
 static void write(Context c,Uri source,Uri target,String srt,String voiceProfiles)throws IOException{
  if(source==null||target==null||source.equals(target))throw new IOException("Tệp video nguồn và ZIP đích không hợp lệ");
  if(srt==null||voiceProfiles==null)throw new IOException("Thiếu phụ đề hoặc metadata phân vai");
  byte[] subtitleBytes=srt.getBytes(StandardCharsets.UTF_8);
  if(subtitleBytes.length>MAX_SUBTITLE_BYTES)throw new IOException("Phụ đề vượt giới hạn 1,5 MB");
  Srt.parse(srt);String profileData=VoiceProfiles.deserialize(voiceProfiles).serialize();
  if(profileData.getBytes(StandardCharsets.UTF_8).length>MAX_PROFILE_BYTES)throw new IOException("Metadata phân vai vượt giới hạn 2 MB");
  String mime=c.getContentResolver().getType(source);String extension=mime==null?null:android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
  if(extension==null||!extension.matches("[a-zA-Z0-9]{1,10}"))extension="bin";
  String video="video."+extension;
  boolean targetTouched=false;
  try(InputStream in=c.getContentResolver().openInputStream(source);OutputStream out=c.getContentResolver().openOutputStream(target,"wt")){
   if(in==null||out==null)throw new IOException("Không mở được tệp");
   targetTouched=true;
   try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(out))){
    zip.setLevel(0);zip.putNextEntry(new ZipEntry(video));long videoBytes=copyLimited(in,zip,MAX_VIDEO_BYTES,"Video vượt giới hạn 4 GB");zip.closeEntry();if(videoBytes==0)throw new IOException("Video nguồn bị rỗng");
    zip.setLevel(6);entry(zip,"subtitles.srt",srt);entry(zip,"voice-profiles.properties",profileData);
    entry(zip,"README.txt","CapCap Android project exchange bundle\\nExtract the ZIP, then import "+video+" and subtitles.srt into your video editor.\\nvoice-profiles.properties stores CapCap speaker and voice assignments as companion metadata.\\nThis is not a native CapCut draft.\\n");
   }
  }catch(IOException|RuntimeException e){
   if(targetTouched)try{android.provider.DocumentsContract.deleteDocument(c.getContentResolver(),target);}catch(Exception ignored){}
   if(e instanceof IOException)throw(IOException)e;
   throw new IOException("Không thể đóng gói dự án",e);
  }
 }
 static Imported read(Context context,Uri source)throws IOException{
  File temporary=null,installed=null;String subtitles=null,profiles=null;boolean videoSeen=false,subtitleSeen=false,profileSeen=false;
  try(InputStream raw=context.getContentResolver().openInputStream(source)){
   if(raw==null)throw new IOException("Không mở được gói ZIP");
   try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(raw))){
    ZipEntry item;int entryCount=0;
    while((item=zip.getNextEntry())!=null){
     if(++entryCount>32)throw new IOException("Gói ZIP có quá nhiều mục");
     String name=item.getName();
     if(name==null||name.isEmpty()||name.contains("/")||name.contains("\\")||name.equals(".")||name.equals(".."))throw new IOException("Tên tệp trong ZIP không an toàn");
     if(item.isDirectory())throw new IOException("Gói ZIP không được chứa thư mục");
     if(name.matches("video\\.[A-Za-z0-9]{1,10}")){
      if(videoSeen)throw new IOException("Gói ZIP có nhiều video");
      String ext=name.substring(name.lastIndexOf('.')+1).toLowerCase(java.util.Locale.ROOT);
      temporary=File.createTempFile("capcap-import-",".tmp",context.getFilesDir());
      try(OutputStream out=new BufferedOutputStream(new FileOutputStream(temporary))){copyLimited(zip,out,MAX_VIDEO_BYTES,"Video trong ZIP vượt giới hạn 4 GB");}
      if(temporary.length()==0)throw new IOException("Video trong ZIP bị rỗng");
      installed=new File(context.getFilesDir(),"project-import-"+UUID.randomUUID().toString()+"."+ext);
      if(!temporary.renameTo(installed))throw new IOException("Không thể lưu video đã nhập");
      temporary=null;videoSeen=true;
     }else if("subtitles.srt".equals(name)){
      if(subtitleSeen)throw new IOException("Gói ZIP có phụ đề trùng lặp");
      subtitles=new String(readLimited(zip,MAX_SUBTITLE_BYTES,"Phụ đề trong ZIP quá lớn"),StandardCharsets.UTF_8);subtitleSeen=true;
     }else if("voice-profiles.properties".equals(name)){
      if(profileSeen)throw new IOException("Gói ZIP có metadata trùng lặp");
      profiles=new String(readLimited(zip,MAX_PROFILE_BYTES,"Metadata phân vai quá lớn"),StandardCharsets.UTF_8);profileSeen=true;
     }else{
      copyLimited(zip,new OutputStream(){public void write(int b){}public void write(byte[] b,int off,int len){}},MAX_PROFILE_BYTES,"Tệp phụ trong ZIP vượt giới hạn");
     }
     zip.closeEntry();
    }
   }
   if(!videoSeen||!subtitleSeen)throw new IOException("Gói ZIP thiếu video hoặc subtitles.srt");
   Srt.parse(subtitles);
   String normalized=VoiceProfiles.deserialize(profileSeen?profiles:"").serialize();
   return new Imported(installed,subtitles,normalized);
  }catch(Exception e){
   if(temporary!=null)temporary.delete();if(installed!=null)installed.delete();
   if(e instanceof IOException)throw(IOException)e;
   throw new IOException("Không thể đọc gói dự án ZIP",e);
  }
 }
 private static byte[] readLimited(InputStream in,int limit,String message)throws IOException{
  ByteArrayOutputStream out=new ByteArrayOutputStream();copyLimited(in,out,limit,message);return out.toByteArray();
 }
 static long copyLimited(InputStream in,OutputStream out,long limit,String message)throws IOException{
  byte[] buffer=new byte[65536];long total=0;int count;
  while((count=in.read(buffer))!=-1){if(count>limit-total)throw new IOException(message);total+=count;out.write(buffer,0,count);}
  return total;
 }
 static void entry(ZipOutputStream zip,String name,String value)throws IOException{zip.putNextEntry(new ZipEntry(name));zip.write(value.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
}
