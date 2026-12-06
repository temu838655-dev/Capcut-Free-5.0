package dev.capcap.mobile;
import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;
public class AiVoiceTest {

 private static void writeLe(java.io.DataOutputStream out,int value,int bytes)throws Exception{for(int i=0;i<bytes;i++)out.write((value>>>(8*i))&255);}
 private static java.io.File makeWav(int rate,int channels,int bits,byte[] pcm)throws Exception{
  java.io.File file=java.io.File.createTempFile("offline-voice-test-",".wav");
  try(java.io.DataOutputStream out=new java.io.DataOutputStream(new java.io.FileOutputStream(file))){
   out.writeBytes("RIFF");writeLe(out,36+pcm.length,4);out.writeBytes("WAVE");out.writeBytes("fmt ");writeLe(out,16,4);
   writeLe(out,1,2);writeLe(out,channels,2);writeLe(out,rate,4);writeLe(out,rate*channels*bits/8,4);
   writeLe(out,channels*bits/8,2);writeLe(out,bits,2);out.writeBytes("data");writeLe(out,pcm.length,4);out.write(pcm);
  }return file;
 }
 @Test public void offlineWavReaderPreservesMonoPcm()throws Exception{
  byte[] pcm={0x34,0x12,0,(byte)0x80};java.io.File file=makeWav(24000,1,16,pcm);
  try{assertArrayEquals(pcm,OfflineVoice.readPcm(file));}finally{assertTrue(file.delete()||!file.exists());}
 }
 @Test public void offlineWavReaderDownmixesStereo()throws Exception{
  byte[] pcm={(byte)0xe8,0x03,0x18,(byte)0xfc,(byte)0xd0,0x07,(byte)0xa0,0x0f};
  java.io.File file=makeWav(24000,2,16,pcm);
  try{byte[] result=OfflineVoice.readPcm(file);assertEquals(4,result.length);assertEquals(0,(short)((result[0]&255)|(result[1]<<8)));assertEquals(3000,(short)((result[2]&255)|(result[3]<<8)));}
  finally{assertTrue(file.delete()||!file.exists());}
 }
 @Test public void offlineWavReaderResamplesToProjectRate()throws Exception{
  byte[] pcm={(byte)0xe8,0x03,(byte)0xb8,0x0b,(byte)0x88,0x13,0x58,0x1b};java.io.File file=makeWav(48000,1,16,pcm);
  try{byte[] result=OfflineVoice.readPcm(file);assertEquals(4,result.length);assertEquals(1000,(short)((result[0]&255)|(result[1]<<8)));assertEquals(5000,(short)((result[2]&255)|(result[3]<<8)));}
  finally{assertTrue(file.delete()||!file.exists());}
 }
 @Test(expected=IOException.class) public void offlineWavReaderRejectsUnsupportedBitDepth()throws Exception{
  java.io.File file=makeWav(24000,1,8,new byte[]{1,2});try{OfflineVoice.readPcm(file);}finally{file.delete();}
 }
 @Test public void overlappingNarrationKeepsHeadroomBelowClipping(){
  assertEquals(20000,AiVoice.mixSample(12000,8000));
  assertEquals(-20000,AiVoice.mixSample(-12000,-8000));
 }
 @Test public void overlappingNarrationSoftLimitsPositiveAndNegativePeaks(){
  int positive=AiVoice.mixSample(30000,12000);
  int negative=AiVoice.mixSample(-30000,-12000);
  assertTrue(positive>24576&&positive<32767);
  assertEquals(-positive,negative);
  int fullPositive=AiVoice.mixSample(32767,32767);
  int fullNegative=AiVoice.mixSample(-32768,-32768);
  assertTrue(fullPositive<=32767&&fullPositive>24576);
  assertTrue(fullNegative>=-32768&&fullNegative< -24576);
  assertTrue(Math.abs(Math.abs(fullPositive)-Math.abs(fullNegative))<=1);
 }
 @Test public void preservesShortAudio()throws Exception{
  byte[] pcm={1,0,2,0};
  assertArrayEquals(pcm,AiVoice.fit(pcm,4));
 }
 @Test(expected=IOException.class) public void rejectsPitchChangingCompression()throws Exception{
  AiVoice.fit(new byte[]{1,0,2,0,3,0,4,0},2);
 }
 @Test public void retriesAtHigherSpeedInsteadOfChangingPitch()throws Exception{
  List<Double> speeds=new ArrayList<>();
  byte[] result=AiVoice.synthesizeToFit((text,speed)->{
   speeds.add(speed);
   int samples=speed<1.1?120:90;
   return new byte[samples*2];
  },"Xin chào",100);
  assertEquals(180,result.length);
  assertEquals(2,speeds.size());
  assertEquals(1.0,speeds.get(0),0.0001);
  assertTrue(speeds.get(1)>1.0);
 }
 @Test public void honorsSelectedBaseSpeed()throws Exception{
  List<Double> speeds=new ArrayList<>();
  AiVoice.synthesizeToFit((text,speed)->{speeds.add(speed);return new byte[80];},"Xin chào",100,1.2);
  assertEquals(1,speeds.size());assertEquals(1.2,speeds.get(0),0.0001);
 }
 @Test(expected=IOException.class) public void rejectsCueThatStillDoesNotFitAfterRetries()throws Exception{
  AiVoice.synthesizeToFit((text,speed)->new byte[300],"Câu quá dài",100);
 }
 @Test(expected=IOException.class) public void rejectsNullPcm()throws Exception{
  AiVoice.fit(null,10);
 }
 @Test(expected=IOException.class) public void rejectsZeroCapacity()throws Exception{
  AiVoice.fit(new byte[]{1,0},0);
 }
 @Test(expected=IOException.class) public void rejectsMalformedPcm()throws Exception{
  AiVoice.fit(new byte[]{1,2,3},10);
 }
 @Test public void compressesSlightlyLongCueToItsSlot()throws Exception{
  byte[] result=AiVoice.synthesizeToFitStretching((text,speed)->new byte[300],"Câu hơi dài",100,1.0);
  assertEquals(200,result.length);
 }
 @Test public void keepsShortCueUntouchedWhenStretching()throws Exception{
  byte[] pcm=new byte[80];
  assertArrayEquals(pcm,AiVoice.synthesizeToFitStretching((text,speed)->pcm,"Ngắn",100,1.0));
 }
 @Test(expected=IOException.class) public void stretchingStillRejectsHugeOverflow()throws Exception{
  AiVoice.synthesizeToFitStretching((text,speed)->new byte[600],"Câu rất dài",100,1.0);
 }
 @Test public void stretchingErrorExplainsHowMuchFasterIsNeeded()throws Exception{
  try{AiVoice.synthesizeToFitStretching((text,speed)->new byte[600],"Câu rất dài",100,1.0);fail();}
  catch(IOException e){assertTrue(e.getMessage(),e.getMessage().contains("3.0"));}
 }
 @Test public void clampsCuesToVideoLength(){
  List<Srt.Cue> cues=new ArrayList<>();
  cues.add(new Srt.Cue(0,2000,"a"));cues.add(new Srt.Cue(9000,12000,"b"));cues.add(new Srt.Cue(10000,11000,"c"));cues.add(new Srt.Cue(9900,10200,"d"));
  List<Srt.Cue> result=AiVoice.clampToVideo(cues,10000);
  assertEquals(2,result.size());
  assertEquals(2000,result.get(0).end);
  assertEquals(10000,result.get(1).end);
  assertEquals("b",result.get(1).text);
 }
 @Test public void unknownVideoLengthKeepsEveryCue(){
  List<Srt.Cue> cues=new ArrayList<>();cues.add(new Srt.Cue(0,2000,"a"));cues.add(new Srt.Cue(9000,12000,"b"));
  assertEquals(2,AiVoice.clampToVideo(cues,0).size());
 }
 @Test public void slotEndsReachNextCueMinusGap(){
  List<Srt.Cue> cues=new ArrayList<>();
  cues.add(new Srt.Cue(0,1000,"a"));cues.add(new Srt.Cue(3000,4000,"b"));cues.add(new Srt.Cue(4100,5000,"c"));
  long[] slots=AiVoice.slotEnds(cues,6000);
  assertEquals(3000-AiVoice.SLOT_GAP_MS,slots[0]);
  assertEquals(4100-AiVoice.SLOT_GAP_MS,slots[1]);
  assertEquals(6000,slots[2]);
 }
 @Test public void lastCueGetsNoTailWithoutKnownVideoLength(){
  List<Srt.Cue> cues=new ArrayList<>();cues.add(new Srt.Cue(0,1000,"a"));
  assertEquals(1000,AiVoice.slotEnds(cues,0)[0]);
 }
}
