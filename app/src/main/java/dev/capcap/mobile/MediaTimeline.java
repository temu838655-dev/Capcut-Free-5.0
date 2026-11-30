package dev.capcap.mobile;

/** Shared microsecond timeline for remuxing independent audio and video tracks. */
final class MediaTimeline {
 final long originUs;
 final long videoEndUs;
 final long audioDurationUs;

 private MediaTimeline(long originUs,long videoEndUs){
  this.originUs=originUs;
  this.videoEndUs=videoEndUs;
  this.audioDurationUs=videoEndUs-originUs;
 }

 static MediaTimeline forReplacement(long videoFirstUs,long audioFirstUs,long videoDurationUs){
  if(videoFirstUs<0||audioFirstUs<0||videoDurationUs<=0)
   throw new IllegalArgumentException("Invalid media timeline");
  final long videoEndUs;
  try{videoEndUs=Math.addExact(videoFirstUs,videoDurationUs);}
  catch(ArithmeticException e){throw new IllegalArgumentException("Video timeline overflow",e);}
  long originUs=Math.min(videoFirstUs,audioFirstUs);
  if(videoEndUs<=originUs)throw new IllegalArgumentException("Empty media timeline");
  return new MediaTimeline(originUs,videoEndUs);
 }

 long toMuxTimeUs(long sourceTimeUs){
  if(sourceTimeUs<originUs)throw new IllegalArgumentException("Sample precedes shared timeline origin");
  return sourceTimeUs-originUs;
 }

 boolean isInsideVideo(long sourceTimeUs){
  return sourceTimeUs>=originUs&&sourceTimeUs<videoEndUs;
 }

 /** Returns the next track to mux (0=video, 1=audio, -1=finished). */
 int nextTrack(long videoTimeUs,long audioTimeUs){
  boolean videoReady=videoTimeUs>=originUs&&videoTimeUs<videoEndUs;
  boolean audioReady=audioTimeUs>=originUs&&audioTimeUs<videoEndUs;
  if(!videoReady&&!audioReady)return -1;
  if(!audioReady)return 0;
  if(!videoReady)return 1;
  return videoTimeUs<=audioTimeUs?0:1;
 }
}
