package fixture;
import javax.xml.XMLConstants;
import javax.xml.parsers.*;
import org.xml.sax.*;
/** Common JAXP safety configuration. Unsupported controls fail closed. */
final class SafeXml {
 static final int LIMIT=2*1024*1024;
 private SafeXml(){}
 static DocumentBuilder builder(boolean namespaceAware)throws Exception{
  DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
  f.setNamespaceAware(namespaceAware);
  f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
  f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
  f.setFeature("http://xml.org/sax/features/external-general-entities",false);
  f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
  f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd",false);
  f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");f.setXIncludeAware(false);f.setExpandEntityReferences(false);
  // JDK JAXP finite limits; unsupported settings fail closed.
  f.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxElementDepth","32");
  f.setAttribute("http://www.oracle.com/xml/jaxp/properties/elementAttributeLimit","32");
  f.setAttribute("http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit","1000");
  DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((p,s)->{throw new SAXException("EXTERNAL_ENTITY_REJECTED");});
  b.setErrorHandler(new DefaultErrorHandler());return b;
 }
 static class DefaultErrorHandler implements ErrorHandler {public void warning(SAXParseException e)throws SAXException{throw e;}public void error(SAXParseException e)throws SAXException{throw e;}public void fatalError(SAXParseException e)throws SAXException{throw e;}}
}
