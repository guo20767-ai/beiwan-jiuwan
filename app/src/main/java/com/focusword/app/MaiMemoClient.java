package com.focusword.app;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.net.URL;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
final class MaiMemoClient {
 interface ConnectionFactory { HttpsURLConnection open(URL url) throws java.io.IOException; }
 private final ConnectionFactory connections;
 MaiMemoClient(){this(url -> (HttpsURLConnection)url.openConnection());}
 MaiMemoClient(ConnectionFactory connections){this.connections=connections;}
 static final String ENDPOINT="https://open.maimemo.com/open/api/v1/memo/study/get_study_progress";
 static final String TODAY_ITEMS_ENDPOINT="https://open.maimemo.com/open/api/v1/memo/study/get_today_items";
 static final class ApiFailure extends Exception {
  final int status; final long retryAfterMillis; ApiFailure(int s,String msg){this(s,msg,0);} ApiFailure(int s,String msg,long retry){super(msg);status=s;retryAfterMillis=retry;}
 }
 static final class VerifiedProgress { final ProgressSnapshot progress; final String serverDay; VerifiedProgress(ProgressSnapshot p,String day){progress=p;serverDay=day;} }
 ProgressSnapshot fetch(String token) throws Exception {return fetchVerified(token).progress;}
 VerifiedProgress fetchVerified(String token) throws Exception {
  HttpsURLConnection conn=connections.open(new URL(ENDPOINT));
  try {
   conn.setRequestMethod("POST"); conn.setConnectTimeout(15000); conn.setReadTimeout(15000);
   conn.setInstanceFollowRedirects(false); conn.setUseCaches(false); conn.setRequestProperty("Cache-Control","no-cache, no-store");
   conn.setRequestProperty("Accept","application/json");
   conn.setRequestProperty("Authorization","Bearer "+token);
   // OpenAPI requestBody is empty. Official demo sends no body for this operation.
   int status=conn.getResponseCode();
   if(status==401 || status==403) throw new ApiFailure(status,"Token 无效、已过期或没有访问权限，请重新绑定。");
   if(status==429) throw new ApiFailure(status,"HTTP 429：墨墨限流，已进入冷却；任务未解锁。",retryAfter(conn.getHeaderField("Retry-After"),System.currentTimeMillis()));
   if(status<200 || status>=300) throw new ApiFailure(status,"服务返回 HTTP "+status+"，稍后重试。");
   String body=readBody(conn);
   return new VerifiedProgress(parse(body),serverDay(conn.getHeaderField("Date"),System.currentTimeMillis()));
  } finally {conn.disconnect();}
 }
 int[] fetchRemainingCounts(String token,String day) throws Exception {
  HttpsURLConnection conn=connections.open(new URL(TODAY_ITEMS_ENDPOINT));
  try {
   conn.setRequestMethod("POST");
   conn.setConnectTimeout(10000);
   conn.setReadTimeout(10000);
   conn.setInstanceFollowRedirects(false);
   conn.setUseCaches(false);
   conn.setRequestProperty("Accept","application/json");
   conn.setRequestProperty("Content-Type","application/json");
   conn.setRequestProperty("Authorization","Bearer "+token);
   conn.setDoOutput(true);
   byte[] payload="{\"is_finished\":false,\"limit\":1000}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
   conn.setFixedLengthStreamingMode(payload.length);
   try(java.io.OutputStream out=conn.getOutputStream()){out.write(payload);}
   int status=conn.getResponseCode();
   if(status<200||status>=300)throw new ApiFailure(status,"明细暂不可用",
      status==429?retryAfter(conn.getHeaderField("Retry-After"),System.currentTimeMillis()):0);
   if(!day.equals(serverDay(conn.getHeaderField("Date"),System.currentTimeMillis())))throw new ApiFailure(0,"日期已变化");
   return parseRemainingCounts(readBody(conn));
  } finally {conn.disconnect();}
 }
 static int[] parseRemainingCounts(String body) throws Exception {
  JSONObject root=new JSONObject(body);
  if(root.has("success")&&!root.getBoolean("success"))throw new ApiFailure(0,"明细暂不可用");
  JSONObject data=root.has("data")?root.getJSONObject("data"):root;
  org.json.JSONArray items=data.getJSONArray("today_items");
  if(items.length()>=1000)throw new ApiFailure(0,"清单可能不完整");
  int review=0, newStudy=0;
  for(int i=0;i<items.length();i++){
   JSONObject item=items.getJSONObject(i);
   Object finished=item.get("is_finished"), isNew=item.get("is_new");
   if(!(finished instanceof Boolean)||!(isNew instanceof Boolean))throw new ApiFailure(0,"明细格式无效");
   if((Boolean)finished)continue;
   if((Boolean)isNew)newStudy++; else review++;
  }
  return new int[]{review,newStudy};
 }
 private static String readBody(HttpsURLConnection conn) throws Exception {
  try(InputStream in=conn.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
   byte[] buf=new byte[4096]; int n;
   while((n=in.read(buf))!=-1) {
    if(out.size()+n>262144)throw new ApiFailure(0,"响应过大，已停止读取。");
    out.write(buf,0,n);
   }
   return new String(out.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
  }
 }
 static String serverDay(String date,long now) throws Exception {
  if(date==null)throw new ApiFailure(0,"服务器未提供日期，无法验证当日任务，未解锁。");
  java.time.Instant serverTime=java.time.ZonedDateTime.parse(date,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
  if(Math.abs(Math.subtractExact(now,serverTime.toEpochMilli()))>300000L)throw new ApiFailure(0,"设备时间与服务器差异超过 5 分钟，请检查系统时间，未解锁。");
  return serverTime.atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate().toString();
 }
 static long retryAfter(String value,long now){
  if(value==null)return 60000;
  try{long seconds=Long.parseLong(value.trim());return Math.max(60000L,Math.min(Long.MAX_VALUE/1000,Math.max(0,seconds))*1000);}
  catch(Exception ignored){try{return Math.max(60000L,java.time.ZonedDateTime.parse(value,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-now);}catch(Exception invalid){return 60000;}}
 }
 static ProgressSnapshot parse(String body) throws Exception {
  JSONObject root=new JSONObject(body);
  if(root.has("success") && !root.getBoolean("success")) {
   String code="UNKNOWN";
   if(root.optJSONArray("errors")!=null && root.optJSONArray("errors").length()>0)
    code=root.optJSONArray("errors").getJSONObject(0).optString("code",code);
   code=code.toLowerCase(java.util.Locale.ROOT);
   int status=code.contains("unauthorized")?401:code.contains("ratelimit")?429:0;
   throw new ApiFailure(status,"墨墨 API 请求未成功，请检查授权或稍后重试。");
  }
  // The official demo unwraps data, then reads progress (or the direct progress object).
  JSONObject data=root.has("data")?root.getJSONObject("data"):root;
  JSONObject progress=data.has("progress")?data.getJSONObject("progress"):data;
  return new ProgressSnapshot(integer(progress,"finished"),integer(progress,"total"),integer(progress,"study_time"));
 }
 private static long integer(JSONObject obj,String key) throws Exception {
  Object v=obj.get(key); if(!(v instanceof Number))throw new Exception("invalid field");
  Number n=(Number)v;
  if(n.doubleValue()<0 || !Double.isFinite(n.doubleValue()) || n.doubleValue()>=0x1p63 || n.doubleValue()!=Math.floor(n.doubleValue()))throw new Exception("invalid field");
  return n.longValue();
 }
}
