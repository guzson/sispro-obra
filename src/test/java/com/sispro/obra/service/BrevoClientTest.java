package com.sispro.obra.service;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Envío por API de Brevo: activación y formato del mensaje. */
class BrevoClientTest {
 @Test void soloEstaActivoConClaveYRemitente(){
  assertFalse(new BrevoClient("","").activo());
  assertFalse(new BrevoClient("xkeysib-123","").activo());
  assertFalse(new BrevoClient("","correo@x.com").activo());
  assertTrue(new BrevoClient("xkeysib-123","correo@x.com").activo());
 }

 @Test void armaElJsonQueEsperaBrevoYEscapaLosTextos() throws Exception {
  String json=BrevoClient.cuerpoJson("envia@x.com","dest@y.com","Ana \"La Jefa\"","Asunto","<b>hola</b>","hola");
  JsonNode n=new ObjectMapper().readTree(json);
  assertEquals("envia@x.com",n.at("/sender/email").asText());
  assertEquals("SISPRO-OBRA",n.at("/sender/name").asText());
  assertEquals("dest@y.com",n.at("/to/0/email").asText());
  assertEquals("Ana \"La Jefa\"",n.at("/to/0/name").asText());
  assertEquals("<b>hola</b>",n.get("htmlContent").asText());
  assertEquals("hola",n.get("textContent").asText());
 }

 @Test void sinNombreUsaElCorreoComoNombre() throws Exception {
  JsonNode n=new ObjectMapper().readTree(BrevoClient.cuerpoJson("envia@x.com","dest@y.com"," ","A","h","t"));
  assertEquals("dest@y.com",n.at("/to/0/name").asText());
 }
}
