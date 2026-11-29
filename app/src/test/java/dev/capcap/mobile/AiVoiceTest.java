package dev.capcap.mobile;
import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;
public class AiVoiceTest {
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
}
