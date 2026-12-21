package fixture;

import java.io.*;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.hc.client5.http.impl.io.DefaultManagedHttpClientConnection;
import org.apache.hc.core5.http.ContentLengthStrategy;
import org.apache.hc.core5.http.config.Http1Config;
import org.apache.hc.core5.http.impl.DefaultContentLengthStrategy;
import org.apache.hc.core5.http.impl.io.ChunkedInputStream;
import org.apache.hc.core5.http.impl.io.DefaultHttpRequestWriterFactory;
import org.apache.hc.core5.http.impl.io.DefaultHttpResponseParserFactory;
import org.apache.hc.core5.http.io.HttpTransportMetrics;
import org.apache.hc.core5.http.io.SessionInputBuffer;
import org.apache.hc.core5.util.CharArrayBuffer;

/** Use the existing Apache chunk/header parsers, but never turn EOF into a
 * completed chunk/trailer line. Scoped to chunked entity input only.
 * No custom HTTP parser, buffering, retry, decompression or close-time drain.
 */
final class StrictChunkConnection extends DefaultManagedHttpClientConnection {
 private static final AtomicLong IDS=new AtomicLong();
 private final Http1Config config;
 StrictChunkConnection(Http1Config config){
  super("strict-chunk-"+IDS.incrementAndGet(),null,null,config,
    DefaultContentLengthStrategy.INSTANCE,DefaultContentLengthStrategy.INSTANCE,
    DefaultHttpRequestWriterFactory.INSTANCE,new DefaultHttpResponseParserFactory(config));
  this.config=config;
 }
 @Override protected InputStream createContentInputStream(long length,SessionInputBuffer buffer,InputStream stream){
  if(length==ContentLengthStrategy.CHUNKED)return new ChunkedInputStream(new RequireCompleteLine(buffer),stream,config);
  return super.createContentInputStream(length,buffer,stream);
 }
 private static final class RequireCompleteLine implements SessionInputBuffer {
  private final SessionInputBuffer delegate;
  RequireCompleteLine(SessionInputBuffer delegate){this.delegate=delegate;}
  public int length(){return delegate.length();}
  public int capacity(){return delegate.capacity();}
  public int available(){return delegate.available();}
  public int read(byte[] b,int off,int len,InputStream in)throws IOException{return delegate.read(b,off,len,in);}
  public int read(byte[] b,InputStream in)throws IOException{return delegate.read(b,in);}
  public int read(InputStream in)throws IOException{return delegate.read(in);}
  public HttpTransportMetrics getMetrics(){return delegate.getMetrics();}
  public int readLine(CharArrayBuffer line,InputStream in)throws IOException{
   int n=delegate.readLine(line,in);
   if(n<0)throw new EOFException("CHUNK_TERMINATOR_INCOMPLETE");
   return n; // real empty line (0) is accepted; actual EOF (-1) is not
  }
 }
}
