package com.focusword.app;

import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;

public class StudyBreakdownTest {
 @Test public void countsOnlyUnfinishedItemsByStudyType() throws Exception {
  assertArrayEquals(new int[]{1,2},MaiMemoClient.parseRemainingCounts(
   "{\"data\":{\"today_items\":[{\"is_new\":false,\"is_finished\":false},"+
   "{\"is_new\":true,\"is_finished\":false},{\"is_new\":true,\"is_finished\":false},"+
   "{\"is_new\":false,\"is_finished\":true}]}}"));
 }
 @Test(expected=MaiMemoClient.ApiFailure.class) public void invalidTypeDoesNotBecomeZero() throws Exception {
  MaiMemoClient.parseRemainingCounts("{\"today_items\":[{\"is_new\":\"false\",\"is_finished\":false}]}");
 }
}
