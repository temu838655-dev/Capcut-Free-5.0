package dev.capcap.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class MediaTimelineTest {
 @Test public void audioStartsBeforeVideoPreservesOffsetAndBoundsEnd(){
  MediaTimeline timeline=MediaTimeline.forReplacement(2_000_000L,1_500_000L,5_000_000L);
  assertEquals(1_500_000L,timeline.originUs);
  assertEquals(500_000L,timeline.toMuxTimeUs(2_000_000L));
  assertEquals(5_500_000L,timeline.audioDurationUs);
  assertTrue(timeline.isInsideVideo(6_999_999L));
  assertFalse(timeline.isInsideVideo(7_000_000L));
 }
 @Test public void audioStartsAfterVideoPreservesLeadingOffset(){
  MediaTimeline timeline=MediaTimeline.forReplacement(1_000_000L,2_250_000L,4_000_000L);
  assertEquals(1_000_000L,timeline.originUs);
  assertEquals(0L,timeline.toMuxTimeUs(1_000_000L));
  assertEquals(1_250_000L,timeline.toMuxTimeUs(2_250_000L));
  assertEquals(4_000_000L,timeline.audioDurationUs);
 }
 @Test public void choosesEarlierSampleToKeepMuxOrder(){
  MediaTimeline timeline=MediaTimeline.forReplacement(1_000_000L,1_000_000L,5_000_000L);
  assertEquals(1,timeline.nextTrack(2_000_000L,1_500_000L));
  assertEquals(0,timeline.nextTrack(1_750_000L,2_000_000L));
  assertEquals(0,timeline.nextTrack(2_000_000L,2_000_000L));
 }
 @Test public void doesNotHideSampleBeforeSharedOrigin(){
  MediaTimeline timeline=MediaTimeline.forReplacement(2_000_000L,2_000_000L,3_000_000L);
  assertEquals(0,timeline.nextTrack(1_999_999L,3_000_000L));
  try{timeline.toMuxTimeUs(1_999_999L);fail("Expected pre-origin sample rejection");}
  catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("origin"));}
 }
 @Test public void stopsTracksAtVideoEnd(){
  MediaTimeline timeline=MediaTimeline.forReplacement(1_000_000L,1_000_000L,2_000_000L);
  assertEquals(1,timeline.nextTrack(3_000_000L,2_999_999L));
  assertEquals(-1,timeline.nextTrack(3_000_000L,3_000_000L));
 }
 @Test public void rejectsInvalidTimestampsAndDuration(){
  assertInvalid(-1,0,1);
  assertInvalid(0,-1,1);
  assertInvalid(0,0,0);
 }
 @Test public void rejectsOverflow(){
  try{
   MediaTimeline.forReplacement(Long.MAX_VALUE-5,0,10);
   fail("Expected overflow rejection");
  }catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("overflow"));}
 }
 @Test public void rejectsSamplesBeforeSharedOrigin(){
  MediaTimeline timeline=MediaTimeline.forReplacement(2_000_000L,1_000_000L,3_000_000L);
  try{
   timeline.toMuxTimeUs(999_999L);
   fail("Expected invalid sample timestamp");
  }catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("origin"));}
 }
 private static void assertInvalid(long videoFirst,long audioFirst,long duration){
  try{MediaTimeline.forReplacement(videoFirst,audioFirst,duration);fail("Expected invalid timeline");}
  catch(IllegalArgumentException expected){assertNotNull(expected.getMessage());}
 }
}
