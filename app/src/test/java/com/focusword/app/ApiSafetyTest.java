package com.focusword.app;
import org.junit.Test;
import static org.junit.Assert.*;
import java.time.Instant;

public class ApiSafetyTest {
 @Test public void validDateUsesShanghaiDay() throws Exception {long now=Instant.parse("2026-10-14T16:00:00Z").toEpochMilli();assertEquals("2026-10-15",MaiMemoClient.serverDay("Wed, 14 Oct 2026 16:00:00 GMT",now));}
 @Test public void staleDateRejected() throws Exception {try{MaiMemoClient.serverDay("Wed, 14 Oct 2026 16:00:00 GMT",Instant.parse("2026-10-14T16:10:00Z").toEpochMilli());fail();}catch(MaiMemoClient.ApiFailure expected){assertEquals(0,expected.status);}}
 @Test public void missingDateRejected() throws Exception {try{MaiMemoClient.serverDay(null,0);fail();}catch(MaiMemoClient.ApiFailure expected){assertEquals(0,expected.status);}}
 @Test public void malformedDateRejected() {boolean rejected=false;try{MaiMemoClient.serverDay("yesterday",0);}catch(Exception expected){rejected=true;}assertTrue(rejected);}
 @Test public void retrySecondsHonored(){assertEquals(120000,MaiMemoClient.retryAfter("120",0));assertEquals(172800000,MaiMemoClient.retryAfter("172800",0));}
 @Test public void retryDateHonored(){long now=Instant.parse("2026-10-14T16:00:00Z").toEpochMilli();assertEquals(120000,MaiMemoClient.retryAfter("Wed, 14 Oct 2026 16:02:00 GMT",now));}
 @Test public void badRetryFallback(){assertEquals(60000,MaiMemoClient.retryAfter(null,0));assertEquals(60000,MaiMemoClient.retryAfter("bad",0));assertEquals(60000,MaiMemoClient.retryAfter("-10",0));}
 @Test public void retryMultiplicationCannotWrap(){assertTrue(MaiMemoClient.retryAfter(Long.toString(Long.MAX_VALUE),0)>86400000);}
 @Test public void nullOrEmptyFieldsRejected(){String[] bodies={"{}","{\"progress\":null}","{\"finished\":null,\"total\":100,\"study_time\":0}","{\"finished\":9223372036854775808,\"total\":100,\"study_time\":0}"};for(String body:bodies){boolean rejected=false;try{MaiMemoClient.parse(body);}catch(Exception expected){rejected=true;}assertTrue(rejected);}}
 @Test public void rateLimitErrorShape(){try{MaiMemoClient.parse("{\"success\":false,\"errors\":[{\"code\":\"COMMON_RATELIMIT\"}]}");fail();}catch(Exception expected){assertTrue(expected instanceof MaiMemoClient.ApiFailure);assertEquals(429,((MaiMemoClient.ApiFailure)expected).status);}}
}
