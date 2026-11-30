package dev.capcap.mobile;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import static org.junit.Assert.*;

public class ProjectBundleTest {
 @Test public void boundedCopyAcceptsExactLimit()throws Exception{
  byte[] source={1,2,3,4,5};ByteArrayOutputStream output=new ByteArrayOutputStream();
  long copied=ProjectBundle.copyLimited(new ByteArrayInputStream(source),output,source.length,"too large");
  assertEquals(source.length,copied);assertArrayEquals(source,output.toByteArray());
 }
 @Test public void boundedCopyRejectsOneByteOverLimit()throws Exception{
  byte[] source={1,2,3};ByteArrayOutputStream output=new ByteArrayOutputStream();
  try{
   ProjectBundle.copyLimited(new ByteArrayInputStream(source),output,2,"Video vượt giới hạn");
   fail("Expected size limit failure");
  }catch(IOException expected){assertEquals("Video vượt giới hạn",expected.getMessage());}
 }
 @Test public void boundedCopyAllowsEmptyStream()throws Exception{
  ByteArrayOutputStream output=new ByteArrayOutputStream();
  ProjectBundle.copyLimited(new ByteArrayInputStream(new byte[0]),output,0,"too large");
  assertEquals(0,ProjectBundle.copyLimited(new ByteArrayInputStream(new byte[0]),new ByteArrayOutputStream(),0,"too large"));
  assertEquals(0,output.size());
 }
}
