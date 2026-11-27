package com.focusword.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class ApiContractTest {
 @Test public void wrappedProgress() throws Exception {ProgressSnapshot p=MaiMemoClient.parse("{\"success\":true,\"data\":{\"progress\":{\"finished\":10,\"total\":20,\"study_time\":114514}}}");assertEquals(10,p.finished);assertEquals(20,p.total);assertEquals(114514,p.studyTime);assertEquals(50,p.percent());}
 @Test public void zeroTotal() throws Exception {assertEquals(0,MaiMemoClient.parse("{\"progress\":{\"finished\":0,\"total\":0,\"study_time\":0}}").percent());}
 @Test public void actualUnauthorizedShape() throws Exception {try{MaiMemoClient.parse("{\"errors\":[{\"code\":\"common_unauthorized\",\"msg\":\"Authorization failed\"}],\"success\":false}");fail();}catch(MaiMemoClient.ApiFailure e){assertEquals(401,e.status);}}
 @Test public void invalidDataIsRejected() throws Exception {String[] invalid={"{\"finished\":-1,\"total\":10,\"study_time\":0}","{\"finished\":1.5,\"total\":10,\"study_time\":0}","{\"finished\":\"1\",\"total\":10,\"study_time\":0}","{\"finished\":1,\"total\":10}","<html>oops</html>"};for(String body:invalid){boolean rejected=false;try{MaiMemoClient.parse(body);}catch(Exception e){rejected=true;}assertTrue(body,rejected);}}
}
