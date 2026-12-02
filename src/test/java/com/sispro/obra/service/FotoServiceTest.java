package com.sispro.obra.service;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;

/** Foto opcional de incidencias: tipo real, tamaño y rutas seguras. */
class FotoServiceTest {
 private static byte[] jpg(){byte[] b=new byte[64];b[0]=(byte)0xFF;b[1]=(byte)0xD8;b[2]=(byte)0xFF;return b;}

 @Test void sinArchivoDevuelveNull(@TempDir Path dir){
  FotoService s=new FotoService(dir.toString());
  assertNull(s.guardar(null));
  assertNull(s.guardar(new MockMultipartFile("foto","","image/jpeg",new byte[0])));
 }

 @Test void guardaUnaFotoJpgConNombreAleatorio(@TempDir Path dir){
  FotoService s=new FotoService(dir.toString());
  String nombre=s.guardar(new MockMultipartFile("foto","mi foto.jpg","image/jpeg",jpg()));
  assertNotNull(nombre);
  assertTrue(nombre.matches("[0-9a-f]{32}\\.jpg"));
  assertNotNull(s.ruta(nombre));
  s.eliminar(nombre);
  assertNull(s.ruta(nombre));
 }

 @Test void rechazaArchivosQueNoSonImagenAunqueLlamenJpg(@TempDir Path dir){
  FotoService s=new FotoService(dir.toString());
  byte[] texto="<script>alert(1)</script>".getBytes();
  assertThrows(IllegalArgumentException.class,()->s.guardar(new MockMultipartFile("foto","x.jpg","image/jpeg",texto)));
 }

 @Test void rechazaFotosDeMasDe5MB(@TempDir Path dir){
  FotoService s=new FotoService(dir.toString());
  byte[] grande=new byte[5*1024*1024+1];grande[0]=(byte)0xFF;grande[1]=(byte)0xD8;grande[2]=(byte)0xFF;
  assertThrows(IllegalArgumentException.class,()->s.guardar(new MockMultipartFile("foto","g.jpg","image/jpeg",grande)));
 }

 @Test void reconoceFormatosPorCabecera(){
  byte[] png={(byte)0x89,'P','N','G',0x0D,0x0A,0x1A,0x0A,0,0,0,0};
  byte[] webp={'R','I','F','F',0,0,0,0,'W','E','B','P'};
  assertEquals("jpg",FotoService.extension(jpg()));
  assertEquals("png",FotoService.extension(png));
  assertEquals("webp",FotoService.extension(webp));
  assertNull(FotoService.extension("%PDF-1.4 ...".getBytes()));
 }

 @Test void noSirveNombresDeArchivoManipulados(@TempDir Path dir){
  FotoService s=new FotoService(dir.toString());
  assertNull(s.ruta("../../etc/passwd"));
  assertNull(s.ruta("..\\secreto.jpg"));
  assertNull(s.ruta("nombre-cualquiera.jpg"));
  assertNull(s.ruta(null));
 }
}
