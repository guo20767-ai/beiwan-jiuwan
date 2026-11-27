package com.focusword.app;

import org.junit.Test;
import static org.junit.Assert.*;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.URL;
import java.security.cert.Certificate;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Test transport only; production defaults to the real HTTPS endpoint and has no demo mode. */
public class ApiTransportTest {
 private static final class Connection extends HttpsURLConnection {
  int status=200; boolean closed=false; boolean networkFailure=false;
  String date=DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.now().atZone(ZoneOffset.UTC));
  String retry="120";
  String body="{\"progress\":{\"finished\":10,\"total\":100,\"study_time\":1000}}";
  Connection() throws Exception{super(new URL(MaiMemoClient.ENDPOINT));}
  public int getResponseCode() throws IOException{if(networkFailure)throw new java.net.SocketTimeoutException();return status;}
  public String getHeaderField(String name){return "Date".equals(name)?date:"Retry-After".equals(name)?retry:null;}
  public InputStream getInputStream(){return new ByteArrayInputStream(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
  public void connect(){} public void disconnect(){closed=true;} public boolean usingProxy(){return false;}
  public String getCipherSuite(){return "test";} public Certificate[] getLocalCertificates(){return null;} public Certificate[] getServerCertificates(){return null;}
 }
 @Test public void officialFormatAndEmptyBodyPreserved() throws Exception{
  Connection c=new Connection();MaiMemoClient.VerifiedProgress p=new MaiMemoClient(url->c).fetchVerified("synthetic-unit-token");
  assertEquals("POST",c.getRequestMethod());assertEquals("Bearer synthetic-unit-token",c.getRequestProperty("Authorization"));
  assertEquals("application/json",c.getRequestProperty("Accept"));assertFalse(c.getDoOutput());assertFalse(c.getInstanceFollowRedirects());assertFalse(c.getUseCaches());assertTrue(c.closed);assertEquals(10,p.progress.finished);
 }
 @Test public void unauthorizedTransportFailsWithoutCompletion() throws Exception{
  Connection c=new Connection();c.status=401;try{new MaiMemoClient(url->c).fetchVerified("synthetic");fail();}catch(MaiMemoClient.ApiFailure e){assertEquals(401,e.status);}assertTrue(c.closed);
 }
 @Test public void throttledTransportRetainsRetryAfter() throws Exception{
  Connection c=new Connection();c.status=429;try{new MaiMemoClient(url->c).fetchVerified("synthetic");fail();}catch(MaiMemoClient.ApiFailure e){assertEquals(429,e.status);assertEquals(120000,e.retryAfterMillis);}assertTrue(c.closed);
 }
 @Test public void serverFailureIsNotSuccess() throws Exception{
  Connection c=new Connection();c.status=503;try{new MaiMemoClient(url->c).fetchVerified("synthetic");fail();}catch(MaiMemoClient.ApiFailure e){assertEquals(503,e.status);}assertTrue(c.closed);
 }
 @Test public void timeoutAlwaysClosesTransport() throws Exception{
  Connection c=new Connection();c.networkFailure=true;try{new MaiMemoClient(url->c).fetchVerified("synthetic");fail();}catch(IOException expected){assertTrue(c.closed);}
 }
 @Test public void missingServerDateDoesNotVerify() throws Exception{
  Connection c=new Connection();c.date=null;try{new MaiMemoClient(url->c).fetchVerified("synthetic");fail();}catch(MaiMemoClient.ApiFailure expected){assertTrue(c.closed);}
 }
 @Test public void hugeResponseFailsClosed() throws Exception{
  Connection c=new Connection();c.body="x".repeat(262145);try{new MaiMemoClient(url->c).fetchVerified("synthetic");fail();}catch(MaiMemoClient.ApiFailure expected){assertTrue(c.closed);}
 }
}
