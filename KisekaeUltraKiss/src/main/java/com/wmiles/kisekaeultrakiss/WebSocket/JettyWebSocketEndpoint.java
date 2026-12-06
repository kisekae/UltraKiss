// Title:        Kisekae UltraKiss
// Version:      5.0 (December 25, 2025)
// Copyright:    Copyright (c) 2002-2025
// Author:       William Miles
// Description:  Kisekae Set System
//
//  This program is free software; you can redistribute it and/or modify
//  it under the terms of the GNU General Public License as published by
//  the Free Software Foundation; either version 3 of the License, or
//  (at your option) any later version.
//
//  This program is distributed in the hope that it will be useful,
//  but WITHOUT ANY WARRANTY; without even the implied warranty of
//  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
//  GNU General Public License for more details.
//
//  You should have received a copy of the GNU General Public License
//  along with this program; if not, write to the Free Software
//  Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA  02110-1301  USA

/*
%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%
%  This copyright notice and this permission notice shall be included in      %
%  all copies or substantial portions of UltraKiss.                           %
%                                                                             %
%  The software is provided "as is", without warranty of any kind, express or %
%  implied, including but not limited to the warranties of merchantability,   %
%  fitness for a particular purpose and noninfringement.  In no event shall   %
%  William Miles be liable for any claim, damages or other liability,         %
%  whether in an action of contract, tort or otherwise, arising from, out of  %
%  or in connection with Kisekae UltraKiss or the use of UltraKiss.           %
%                                                                             %
%  William Miles                                                              %
%  144 Oakmount Rd. S.W.                                                      %
%  Calgary, Alberta                                                           %
%  Canada  T2V 4X4                                                            %
%                                                                             %
%  w.miles@wmiles.com                                                         %
%                                                                             %
%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%
*/

package com.wmiles.kisekaeultrakiss.WebSocket;

/**
 *
 * @author william
 */
import com.wmiles.kisekaeultrakiss.Kisekae.Audio;
import com.wmiles.kisekaeultrakiss.Kisekae.ColorFrame;
import com.wmiles.kisekaeultrakiss.Kisekae.Configuration;
import com.wmiles.kisekaeultrakiss.Kisekae.ImageFrame;
import com.wmiles.kisekaeultrakiss.Kisekae.Kisekae;
import com.wmiles.kisekaeultrakiss.Kisekae.KissFrame;
import com.wmiles.kisekaeultrakiss.Kisekae.MainFrame;
import com.wmiles.kisekaeultrakiss.Kisekae.MediaFrame;
import com.wmiles.kisekaeultrakiss.Kisekae.OptionsDialog;
import com.wmiles.kisekaeultrakiss.Kisekae.TextFrame;
import com.wmiles.kisekaeultrakiss.Kisekae.FileLoader;
import com.wmiles.kisekaeultrakiss.Kisekae.ZipManager;
import com.wmiles.kisekaeultrakiss.WebSearch.WebSearchFrame;
import java.awt.AWTException;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import static java.lang.System.exit;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.eclipse.jetty.websocket.api.Session;
import org.eclipse.jetty.websocket.api.Callback;
import org.eclipse.jetty.websocket.api.annotations.OnWebSocketClose;
import org.eclipse.jetty.websocket.api.annotations.OnWebSocketOpen;
import org.eclipse.jetty.websocket.api.annotations.OnWebSocketMessage;
import org.eclipse.jetty.websocket.api.annotations.OnWebSocketError;
import org.eclipse.jetty.websocket.api.annotations.WebSocket;

@WebSocket(autoDemand = true)
public class JettyWebSocketEndpoint 
{
   private static int id = 0 ;
   private static long timeout = 5*60*1000 ;   // 5 minute session timeout
   private static long timeoutstart = 0 ;      // Start timeout time
   private boolean warningsent = false ;       // timeout warning sent
   private static int busytimeout = 300 ;      // partial binary send timeout  
   private static int busywait = 10 ;          // sleep time while waiting
   private static Timer timer = null ;         // notify timer
   private long createtime = 0 ;
   private long time = 0 ;
	private Session session ;                   // set on websocket open
   private Thread processThread ;              // sends screen image to client
   private Thread timeoutThread ;              // watches for no activity
	private static ArrayList<JettyWebSocketEndpoint> sessions = new ArrayList<JettyWebSocketEndpoint>();
   private final Map<Session, FileUploadClass> fosMap = Collections.synchronizedMap(new HashMap<>());
   private final Queue<String> queue = new LinkedList<>();
   private final byte[] imageheader = {0} ;    // binary type for image transfer
   private final byte[] fileheader = {1} ;     // binary type for file transfer
   private final byte[] soundheader = {2} ;    // binary type for audio transfer
   private final byte[] clippedheader = {3} ;  // binary type for clipped image
   private boolean socketBusy = false ;        // Set true if file transfer to client
   private boolean bufferBusy = false ;        // Set true if partial buffer is sent
   private boolean audioIsPlaying = false ;    // Set true audio sent and no stop
   private boolean debug = false ;             // Set true if websocket debug
   private String clientlogfile = null ;       // Client log file name
   
   /*
   * WebSocket functions
   */
   
   @OnWebSocketOpen
   public void onOpen(Session session) 
   {
   	this.session = session;
    	sessions.add(this);   
      JettyServer server = Kisekae.getServer() ;
      createtime = server.getCreateTime() ;
		time = System.currentTimeMillis() - createtime ;
      String clientIP = session.getRemoteSocketAddress().toString() ;
      System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: connect to " + clientIP);
      Kisekae.setClientIP(clientIP) ;
      processThread = new ProcessThread() ;
      processThread.setName("Screen Capture " + (id++)) ;
      processThread.start() ;      
      timeoutThread = new TimeoutThread() ;
      timeoutThread.setName("Timeout Thread") ;
      timeoutThread.start() ;      
   }

   // Text messages
   @OnWebSocketMessage
   public void onMessage(String message) 
   {
     	if (session == null) return ;
		time = System.currentTimeMillis() - createtime ;

      if (message.startsWith("debug")) debug = true ;
      
      if (debug || !(message.startsWith("mouse") || message.contains("cursor") || message.startsWith("refresh")))
      {
         if (debug || OptionsDialog.getDebugWebSocket() 
                 || message.startsWith("file") || message.startsWith("audio")
                 || message.startsWith("close") || message.startsWith("screen")
                 || message.startsWith("retransmit") || message.startsWith("notify"))
         {
            System.out.println("[" + time + "] "+"Message receive: " + message);
         }
      }
      
      // Resource image url  "image /Image/name.png"
      if (message.startsWith("image")) 
      {
   		try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 1) return ;
            URL imageUrl = Kisekae.getResource(tokens[1]) ;
            if (imageUrl != null)
            {
               BufferedImage bi = ImageIO.read(imageUrl);
               ByteArrayOutputStream out = new ByteArrayOutputStream();
               ImageIO.write(bi, "png", out);
               ByteBuffer byteBuffer = ByteBuffer.wrap(addHeader(imageheader,out.toByteArray()));
               session.sendBinary(byteBuffer, Callback.NOOP);
               out.close();
               byteBuffer.clear();
            }
   		} 
         catch (IOException e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: image sendBinary exception: " + e.getMessage());   
  				e.printStackTrace();
			}
     	}
        
      // robot full screen capture
      if (message.equals("capture")) 
      {
			try 
         {
				BufferedImage bi = ScreenCapture.captureScreenImage() ;
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				ImageIO.write(bi, "png", out);
				ByteBuffer byteBuffer = ByteBuffer.wrap(addHeader(imageheader,out.toByteArray()));
				session.sendBinary(byteBuffer, Callback.NOOP);
				out.close();
				byteBuffer.clear();
            if (OptionsDialog.getDebugWebSocket())
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: capture screen.");   
			} 
         catch (Exception e) 
         {
            if (e instanceof AWTException)
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: screen capture exception: " + e.getMessage());   
            else
 					e.printStackTrace();
			}
      }    
            
      // request client close websocket "close reason"
      if (message.startsWith("close")) 
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 1) return ;
            if ("window".equals(tokens[1]))
            {
               MainFrame mainframe = Kisekae.getMainFrame() ;
               if (mainframe != null) 
               {
                  Runnable runner = new Runnable()
                  { public void run() { mainframe.close() ; } } ;
                  javax.swing.SwingUtilities.invokeLater(runner) ; 
               }
               else
               {
                  closeWebSocket() ;
                  exit(1) ;
               }
            }
            if ("close".equals(tokens[0]))
            {
               send(message) ;            // ask client to close socket
            }
			} 
         catch (Exception e) 
         {
            if (e instanceof AWTException)
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: close exception: " + e.getMessage());   
            else
 					e.printStackTrace();
			}
      }
            
      // Kisekae screen dimension  "screen width height"
      if (message.startsWith("screen")) 
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 2) return ;
            int width = Integer.parseInt(tokens[1]) ;
            int height = Integer.parseInt(tokens[2]) ;
            Kisekae.setScreenSize(new Dimension(width,height)) ;
            Kisekae.setClientScreen();
			} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: screen dimensions exception: " + e.getMessage());   
        	}
      }    
            
      // Screen refresh rate  "refreshrate N"
      if (message.startsWith("refreshrate")) 
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 2) return ;
            int rate = Integer.parseInt(tokens[1]) ;
            Kisekae.setRefreshRate(rate) ;
            MainFrame mf = Kisekae.getMainFrame() ;
            boolean showingcopyright = mf.getCopyrightStatus() ;
            if (showingcopyright) mf.showStatus(null) ;
			} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: refreshrate exception: " + e.getMessage());   
        	}
      }    
 
      // robot mouse movements  "mousemove X Y"
      if (message.startsWith("mousemove"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 2) return ;
            int X = Integer.parseInt(tokens[1]) ;
            int Y = Integer.parseInt(tokens[2]) ;
            ScreenCapture.mouseMove(X,Y);
            setTimeoutStart() ;
			} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: mouse move exception: " + e.getMessage());   
         }
      }
 
      // robot mouse movements  "mouseup X Y button"
      if (message.startsWith("mouseup"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 2) return ;
            int X = Integer.parseInt(tokens[1]) ;
            int Y = Integer.parseInt(tokens[2]) ;
            int button = Integer.parseInt(tokens[3]) ;
            ScreenCapture.mouseUp(X,Y,button);
            setTimeoutStart() ;
			} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: mouse up exception: " + e.getMessage());   
         }
      }
 
      // robot mouse movements  "mousedown X Y button"
      if (message.startsWith("mousedown"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 3) return ;
            int X = Integer.parseInt(tokens[1]) ;
            int Y = Integer.parseInt(tokens[2]) ;
            int button = Integer.parseInt(tokens[3]) ;
            ScreenCapture.mouseDown(X,Y,button);
            setTimeoutStart() ;
   		} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: mouse down exception: " + e.getMessage());   
         }
      }
 
      // robot mouse movements  "mousewheel X Y mode ctrl"
      if (message.startsWith("mousewheel"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 4) return ;
            int X = Integer.parseInt(tokens[1]) ;
            int Y = Integer.parseInt(tokens[2]) ;
            int mode = Integer.parseInt(tokens[3]) ;
            boolean ctrl = Boolean.parseBoolean(tokens[4]) ;
            ScreenCapture.mouseWheel(X,Y,mode,ctrl);
            setTimeoutStart() ;
			} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: mouse wheel exception: " + e.getMessage());   
         }
      }
    
      // robot mouse movements  "keypress keycode"
      if (message.startsWith("keypress"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 1) return ;
            Object o = KeyCodeMapper.getJavaKeyCode(tokens[1]) ;
            if (!(o instanceof KeyCodeMapper.KeyClass)) 
               throw new Exception(tokens[1] + " is Undefined key") ;
            if (((KeyCodeMapper.KeyClass) o).shift)
            {
               ScreenCapture.keyPress(KeyEvent.VK_SHIFT) ;
               ScreenCapture.keyPress(((KeyCodeMapper.KeyClass) o).key);
            }
            else
               ScreenCapture.keyPress(((KeyCodeMapper.KeyClass) o).key);
            if (((KeyCodeMapper.KeyClass) o).key == KeyEvent.VK_ESCAPE)
               sendFullScreen() ;
            setTimeoutStart() ;
   		} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: key press exception: " + e.getMessage());   
         }
      }
    
      // robot mouse movements  "keyrelease keycode"
      if (message.startsWith("keyrelease"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            Object o = KeyCodeMapper.getJavaKeyCode(tokens[1]) ;
            if (tokens.length < 1) return ;
            if (!(o instanceof KeyCodeMapper.KeyClass)) 
               throw new Exception(tokens[1] + " is Undefined key") ;
            if (((KeyCodeMapper.KeyClass) o).shift)
            {
               ScreenCapture.keyRelease(((KeyCodeMapper.KeyClass) o).key);
               ScreenCapture.keyRelease(KeyEvent.VK_SHIFT) ;
            }
            else
               ScreenCapture.keyRelease(((KeyCodeMapper.KeyClass) o).key);
            setTimeoutStart() ;
			} 
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: key release exception: " + e.getMessage());   
         }
      }
       
      // fileupload filename size source
      if (message.startsWith("fileupload"))
      {
			try 
         {
            int filesize = 0 ;
            MainFrame mf = Kisekae.getMainFrame() ;
            String [] tokens = message.split(" ") ;
            if ("fileupload".equals(tokens[0]))
            {
               if (tokens.length < 3) return ;
               try { filesize = Integer.parseInt(tokens[2]) ; }
               catch (NumberFormatException e) { }
               int maxdownload = OptionsDialog.getDownloadSize() ;
               if ((filesize/1024) > maxdownload && maxdownload > 0)
               {
                  System.out.println("JettyWebSocketEndpoint: sending file size warning.");
                  send("cancelupload") ;
                  send("alert File exceeds maximum upload size.  Limit is " + OptionsDialog.getDownloadSize() + " KB.") ;
                  return ;
               }
                              
               String filename = tokens[1] ;
               int n = filename.lastIndexOf('.') ;
               String ext = (n > 0) ? filename.substring(n) : "" ;
               File f = File.createTempFile("UltraKiss-", ext) ;
               FileOutputStream os = new FileOutputStream(f) ;
               fosMap.put(session, new FileUploadClass(f,os)) ;               
               if (OptionsDialog.getDebugWebSocket())
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: file upload to server start, " + f.getPath()) ;
               if (mf != null) mf.showStatus("WebSocket uploading file " + filename + " from client browser.") ;
            }
            if ("fileuploadprogress".equals(tokens[0]))
            {
               if (tokens.length < 3) return ;
               String filename = tokens[1] ;   
               if (mf != null) mf.showStatus("WebSocket uploading file " + filename + " from client browser.  " + tokens[2] + "% complete.") ;
            }
            if ("fileuploadend".equals(tokens[0]))
            {
               if (tokens.length < 3) return ;
               String filename = tokens[1] ;   
               FileUploadClass attributes = fosMap.get(session);
               if (OptionsDialog.getDebugWebSocket())
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: file upload to server end, " + filename) ;
               if (mf != null) mf.showStatus(null) ;
               if (attributes == null) throw new Exception("No file attributes for session " + session) ;
               File f = attributes.file ;    
               FileOutputStream os = attributes.os ;
               os.close() ;
               
               // Rename temporary file to original file name.
               
               String parent = f.getParent() ;
               File rename = new File(parent,filename) ;
               boolean b = f.renameTo(rename) ;
               if (b) attributes.file = rename ;
               if (OptionsDialog.getDebugWebSocket())
               {
                  if (b) System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: " + f.getPath() + " successfully renamed to " + attributes.file.getPath()) ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: file upload success, " + attributes.file.getPath()) ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: file upload size, " + tokens[2]) ;
               }
         
               // Open file in UltraKiss.  Run this on the EDT thread.

               int source = Integer.parseInt(tokens[3]) ;
               String editimport = (tokens.length > 4) ? tokens[4] : "" ;
               KissFrame frame = KissFrame.getFrameByIdentifier(source) ;
               String frameclass = (frame != null) ? frame.getClass().getSimpleName() : "Unknown" ;
               if (OptionsDialog.getDebugWebSocket())
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: file upload parent frame is " + frameclass + " (" + editimport + ")") ;
               
        			Runnable awt = new Runnable()
        			{ 
                  public void run() 
                  { 
                     if ("MainFrame".equals(frameclass))
                     {
                        if ("import".equals(editimport))
                           Kisekae.importfile(attributes.file.getPath()) ; 
                        else if ("importpalette".equals(editimport))
                           Kisekae.importcelpalette(attributes.file.getPath()) ; 
                        else if ("expand".equals(editimport))
                           Kisekae.expandfile(attributes.file.getPath()) ; 
                        else
                           Kisekae.loadfile(attributes.file.getPath()) ; 
                     }
                     if ("TextFrame".equals(frameclass))
                        ((TextFrame) frame).loadfile(attributes.file.getPath()) ; 
                     if ("ImageFrame".equals(frameclass))
                        ((ImageFrame) frame).loadfile(attributes.file.getPath()) ; 
                     if ("ColorFrame".equals(frameclass))
                        ((ColorFrame) frame).loadfile(attributes.file.getPath()) ; 
                     if ("ZipManager".equals(frameclass))
                        ((ZipManager) frame).loadfile(attributes.file.getPath()) ; 
                     if ("MediaFrame".equals(frameclass))
                        ((MediaFrame) frame).loadfile(attributes.file.getPath()) ; 
                  } 
               } ;
        			SwingUtilities.invokeLater(awt) ;
            }
            if ("fileuploadlogfileend".equals(tokens[0]))
            {
               if (tokens.length < 1) return ;
               String filename = tokens[1] ;   
               FileUploadClass attributes = fosMap.get(session);
               if (OptionsDialog.getDebugWebSocket())
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: upload logfile to server end, " + filename) ;
               if (mf != null) mf.showStatus(null) ;
               if (attributes == null) throw new Exception("No logfile attributes for session " + session) ;
               File f = attributes.file ;    
               FileOutputStream os = attributes.os ;
               os.close() ;
               if (OptionsDialog.getDebugWebSocket())
               {
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: logfile upload success, " + f.getPath()) ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: logfile upload size, " + tokens[2]) ;
               }
         
               // Save the log file to the server.

               File destination = new File(filename) ;
               if (destination.exists()) destination.delete() ;
               destination.createNewFile() ;
               InputStream in = new FileInputStream(f) ;
               OutputStream out = new FileOutputStream(destination) ;
               byte[] buffer = new byte[1024] ;
               int length;
               while ((length = in.read(buffer)) > 0) {
                  out.write(buffer, 0, length);
               } 
               clientlogfile = (f != null) ? f.getPath() : null ;
               if (OptionsDialog.getDebugWebSocket())
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: logfile " + filename + " successfully saved.");
               TextFrame tf = new TextFrame() ;
               tf.loadfile(clientlogfile) ; 
               tf.setVisible(true);
               try { Thread.currentThread().sleep(200) ; }
               catch (InterruptedException e) { }
               Cursor cursor = Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR) ;
               String jsCursor = CursorNameMapper.getJavascriptCursorStyleCode(cursor.getName()) ;
               send("cursor " + jsCursor);
            }
         }
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: file upload exception: " + e.getMessage());   
         }
      }
       
      // audiostop id filename
      if (message.startsWith("audiostop"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 2) return ;
            String filename = tokens[2] ;
            int source = Integer.parseInt(tokens[1]) ;
            Audio audio = Audio.getAudioByIdentifier(source) ;
            String audioclass = (audio != null) ? audio.getClass().getSimpleName() : "Unknown" ;
            String name = (audio != null) ? audio.getPublicName() : null ;
            name = (name != null) ? removeSpaces(name,"_") : "Unknown" ;
            if (OptionsDialog.getDebugWebSocket())
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: audio stop, parent class is " + audioclass + " for " + name) ;
               
     			Runnable awt = new Runnable()
     			{ 
               public void run() 
               { 
                  // fire an event so audio listeners recognizes the stop.
                  if (audio != null) audio.sendStopEvent() ;
                  audioIsPlaying = false ;
               } 
            } ;
     			SwingUtilities.invokeLater(awt) ;
         }
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: audio stop exception: " + e.getMessage());   
         }
      }
      
       
      // retransmit id filename
      if (message.startsWith("retransmit"))
      {
			try 
         {
            String [] tokens = message.split(" ") ;
            if (tokens.length < 2) return ;
            String filename = tokens[2] ;
            int source = Integer.parseInt(tokens[1]) ;
            Audio audio = Audio.getAudioByIdentifier(source) ;
            if (audio == null) 
            {
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: audio retransmit ignored, + cannot identify object for " + filename) ;
               return ;
            }
            
            String audioclass = audio.getClass().getSimpleName() ;
            String name = audio.getPublicName() ;
            name = (name != null) ? removeSpaces(name,"_") : "Unknown" ;
            if (OptionsDialog.getDebugWebSocket())
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: audio retransmit, parent class is " + audioclass + " for " + name) ;
            
            int size = audio.getBytes() ;
            send("audioopen " + source + " " + name + " " + size) ;
            sendAudio(audio.getInputStream(),name,size) ;
         }
         catch (Exception e) 
         {
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: retransmit exception: " + e.getMessage());   
         }         
      }     
      
       
      // notify cursor message
      if (message.startsWith("setcursor"))
      {
         Kisekae.notifyCursor() ;
      } 
      
       
      // notify message
      if (message.startsWith("notify"))
      {
         int n = message.indexOf(" ") ;
         if (n < 0) return ;
         String s = message.substring(n+1) ;
         s = s.trim() ;
         MainFrame mf = Kisekae.getMainFrame() ;
         if (mf != null) mf.showStatus(s) ;      
         
         // Cancel the notification 5 seconds after the last notification.

         if (timer != null) timer.stop() ;
         timer = new Timer(5000, e -> 
         {
            MainFrame mf1 = Kisekae.getMainFrame() ;
            if (mf1 != null) mf1.showStatus(null) ;  
            timer = null ;
         });
         timer.setRepeats(false); 
         timer.start();
      }
   }
   
   /*
    * We receive binary data when the client is sending a file.  These files
    * are typically LZH or ZIP files or TXT or other images intended to be
    * opened by UltraKiss.  The data is written to a temporary file created
    * on the 'fileupload filename size source' text message.  The file output
    * stream is stored in an attribute object for this temporary file.
    */
   
   @OnWebSocketMessage
   public void onWebSocketBinary(ByteBuffer message, Callback callback)
   {
		time = System.currentTimeMillis() - createtime ;
      try
      {
         // Handle binary chunks
         byte[] data = new byte[message.remaining()];
         message.get(data);
         if (OptionsDialog.getDebugWebSocket())
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: Received binary data length: " + data.length);
         FileUploadClass attributes = fosMap.get(session);
         if (attributes != null) 
         {
            // Write the received bytes to the file
            FileOutputStream os = attributes.os ;
            os.write(data, 0, data.length);
         }
         callback.succeed() ;
      }
      catch (Exception e) 
      {
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: receive binary message exception " + e.getMessage());   
         callback.fail(e);
      }
    }

   
   
   @OnWebSocketClose
   public void onClose(Session session, int statusCode, String reason) 
   {
      sessions.remove(this);
      System.out.println("JettyWebSocketEndpoint: OnClose statusCode = " + statusCode + ", reason = " + reason + ", sessions = " + sessions.size());
      if (processThread != null) processThread.interrupt() ;
      if (timeoutThread != null) timeoutThread.interrupt() ;
      try { Thread.currentThread().sleep(200) ; } catch (InterruptedException e) { }
      Kisekae.exit() ;
   }

   @OnWebSocketError
   public void onError(Throwable t) 
   {
		time = System.currentTimeMillis() - createtime ;
      System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: OnError exception " + t.getMessage());
      onClose(null,0,t.getMessage()) ;
   }

   
   /* 
   * Miscellaneous functions
   */

	public static ArrayList<JettyWebSocketEndpoint> getAllSessions() 
   {
		return sessions;
	}
   
	public String getClientLogFile() { return clientlogfile ; }

   // Images are sent to the client as binary data.   
   
	public void sendImage(byte[] data) 
   {
		if (session == null)	return;		
		time = System.currentTimeMillis() - createtime ;
		try 
      {        	
			ByteBuffer byteBuffer = ByteBuffer.wrap(addHeader(imageheader,data));
			session.sendBinary(byteBuffer, Callback.NOOP);
         byteBuffer.clear();
      } 
      catch (Exception e) 
      { 
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendImage exception " + e.getMessage());   
         e.printStackTrace(); 
      }
   }

   // Messages are sent to the client as text data.   
   
	public void send(String message) 
   {
		if (session == null) return;	
		time = System.currentTimeMillis() - createtime ;
   
      if (javax.swing.SwingUtilities.isEventDispatchThread())
      {
      	Thread thread = new Thread()
			{ 
            public void run() 
            { 
               setName("SendText " + message) ;
               send(message) ; 
            } 
         } ;
   		thread.start() ;
         return ;
      }
      
		try 
      {  
         while (socketBusy)
         {
            try { Thread.currentThread().sleep(busywait) ; }
            catch (InterruptedException e) { }
         }
         
         socketBusy = true ;
         if (debug || !(message.startsWith("mouse") || message.startsWith("cursor")))
            System.out.println("[" + time + "] "+"Message send: " + message);
         session.sendText(message, new Callback() {
            @Override
            public void succeed() {
               // Handle success (optional)
               socketBusy = false ;
            }
                
            @Override
            public void fail(Throwable cause) {
               // Handle failure (e.g., client disconnected)
        	   	time = System.currentTimeMillis() - createtime ;
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendText failed: " + cause.getMessage());
               socketBusy = false ;
      //         session.close(); // Consider closing the session on failure
            }
         });
      } 
      catch (Exception e) 
      { 
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendText exception " + e.getMessage());   
         e.printStackTrace(); 
      }
      finally
      {
         socketBusy = false ;         
      }
   }
   
 
   // File data is sent to the client as binary data.  This sends the complete
   // file in chunks which is then reassembled into one message by the client.
   
	public void sendFile(File file) 
   {
		if (session == null)	return;		
      if (file == null) return ;
     
      if (javax.swing.SwingUtilities.isEventDispatchThread())
      {
			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendFile "+file.getName()+" on EDT, starting new thread for websocket transfer.") ;   
      	Thread thread = new Thread()
			{ 
            public void run() 
            { 
               setName("SendFile " + file.getName()) ;
               sendFile(file) ; 
            } 
         } ;
   		thread.start() ;
         return ;
      }
      
      MainFrame mf = Kisekae.getMainFrame() ;
      if (mf != null) mf.showStatus("WebSocket uploading file " + file.getName() + " to client browser.") ;
                         
		try 
      {  
         while (socketBusy)
         {
            try { Thread.currentThread().sleep(busywait) ; }
            catch (InterruptedException e) { }
         }
         
         socketBusy = true ;
         FileInputStream fis = new FileInputStream(file) ;
         byte[] buffer = new byte[1024*32]; // 32KB buffer
         long totalBytes = file.length() ;
         boolean first = true ;
         int bytesRead;
         int chunks = 0 ;
         int offset = 0 ;
         double lastSentThreshold = 0 ;
         ByteBuffer data ;
         
         while ((bytesRead = fis.read(buffer)) != -1) {
            // Create a ByteBuffer for the current chunk
            if (first)
               data = ByteBuffer.wrap(addHeader(fileheader,buffer), 0, bytesRead+fileheader.length);
            else 
               data = ByteBuffer.wrap(buffer, 0, bytesRead);
            first = false ;
            chunks++ ;
            offset += bytesRead ;
            final int bytesSent = bytesRead ;
            final long cummulativesent = offset ;
            boolean last = (offset >= totalBytes) ;
            
            // Send the binary data (use sendBytes for blocking or async with callback)
            bufferBusy = true ;
            session.sendPartialBinary(data, last, new Callback() {
               static double lastSentThreshold = 0 ;    
               @Override
               public void succeed() {
                  // Handle success (optional)
        				time = System.currentTimeMillis() - createtime ;
                  long percentComplete = (cummulativesent * 100) / totalBytes ;
                  if (percentComplete >= lastSentThreshold + 10) {
                     lastSentThreshold = Math.floor(percentComplete / 10) * 10; 
                     if (mf != null) mf.showStatus("WebSocket uploading file " + file.getName()  + " " + percentComplete + " percent complete.") ;                         
                  }
                  if (last) 
                  {
                     socketBusy = false ;
                     lastSentThreshold = 0 ;
                  }
                  bufferBusy = false ;
               }
                
               @Override
               public void fail(Throwable cause) {
                  // Handle failure (e.g., client disconnected)
        				time = System.currentTimeMillis() - createtime ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: File chunk send failed: " + cause.getMessage());
                  socketBusy = false ;
                  bufferBusy = false ;
                  lastSentThreshold = 0 ;
//                  session.close(); // Consider closing the session on failure
               }
            });
                  
            // Wait for the partial buffer to complete sending.  This is to handle
            // backpressure so we don't send faster than the network can handle.
            // Wait for asynchronous delivery to complete.  Failure to do this
            // can cause clicks and other odd things with sound playback.

            int waittime = 0 ;
            while (bufferBusy)
            {
               try { Thread.currentThread().sleep(busywait) ; }
               catch (InterruptedException e) { }
               waittime += busywait ;
               if (waittime > busytimeout)
               {
        				time = System.currentTimeMillis() - createtime ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: send file buffer " + chunks + ", timeout exceeds " + busytimeout +"ms, continuing.");
                  break ;
               }
            }
				data.clear();            
         }
         
         setTimeoutStart() ;
         send("filesaveend " + removeSpaces(file.getName(),"_") + " " + offset) ;
      }
      catch (FileNotFoundException e)
      {
         socketBusy = false ;
			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendFile exception " + e.getMessage()) ;            
      }
      catch (Exception e) 
      { 
         socketBusy = false ;
			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendFile exception " + e.getMessage()) ;   
         e.printStackTrace() ; 
      }
      finally
      {
         socketBusy = false ;         
         if (mf != null) mf.showStatus(null) ;
      }
   }
   
 
   // File data is sent to the client as binary data.  This sends the complete
   // file in chunks which is then reassembled into one message by the client.
   // Audio is not played on the EDT thread so a websocket transfer is safe.
  
	public void sendAudio(InputStream stream, String name, int length) 
   {
		if (session == null)	return ;		
      if (stream == null) return ;
      
      if (javax.swing.SwingUtilities.isEventDispatchThread())
      {
			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendAudio "+name+" on EDT, starting new thread for websocket transfer.") ;   
      	Thread thread = new Thread()
			{ 
            public void run() 
            { 
               setName("SendAudio " + name) ;
               sendAudio(stream,name,length) ; 
            } 
         } ;
   		thread.start() ;
         return ;
      }
      
      MainFrame mf = Kisekae.getMainFrame() ;
      if (mf != null) mf.showStatus("WebSocket uploading audio " + name + " to client browser.") ;                         
      
		try 
      {  
         while (socketBusy)
         {
            try { Thread.currentThread().sleep(busywait) ; }
            catch (InterruptedException e) { }
         }
         
         socketBusy = true ;
         byte[] buffer = new byte[1024*32]; // 32KB buffer
         long totalBytes = length ;
         boolean first = true ;
         int bytesRead;
         int chunks = 0 ;
         int offset = 0 ;
         ByteBuffer data ;
         
         while ((bytesRead = stream.read(buffer)) != -1) {
            // Create a ByteBuffer for the current chunk
            if (first)
               data = ByteBuffer.wrap(addHeader(soundheader,buffer), 0, bytesRead+soundheader.length);
            else 
               data = ByteBuffer.wrap(buffer, 0, bytesRead);
            first = false ;
            chunks++ ;
            offset += bytesRead ;
            final int bytesSent = bytesRead ;
            final long cummulativesent = offset ;
            final int chunk = chunks ;
            boolean last = (offset >= totalBytes) ;
            
            // Send the binary data (use sendBytes for blocking or async with callback)
            bufferBusy = true ;
  				long starttime = System.currentTimeMillis()  - createtime ;
            session.sendPartialBinary(data, last, new Callback() {
               static double lastSentThreshold = 0 ;    
               @Override
               public void succeed() {
                  // Handle success (optional)
        				time = System.currentTimeMillis() - createtime ;
                  long percentComplete = (cummulativesent * 100) / totalBytes ;
                  if (percentComplete >= lastSentThreshold + 10) {
                     lastSentThreshold = Math.floor(percentComplete / 10) * 10; 
                     if (mf != null) mf.showStatus("WebSocket uploading audio " + name + " " + percentComplete + " percent complete.") ;                         
                  }
                  if (last) 
                  {
                     socketBusy = false ;
                     lastSentThreshold = 0 ;  
                  }
                  bufferBusy = false ;
               }
                
               @Override
               public void fail(Throwable cause) {
                  // Handle failure (e.g., client disconnected)
        				time = System.currentTimeMillis() - createtime ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: Audio chunk send failed: " + cause.getMessage() + " chunk " + chunk + " time = " + (time-starttime));
                  socketBusy = false ;
                  bufferBusy = false ;
                  lastSentThreshold = 0 ;  
//                  session.close(); // Consider closing the session on failure
               }
            });
                  
            // Wait for the partial buffer to complete sending.  This is to handle
            // backpressure so we don't send faster than the network can handle.
            // Wait for asynchronous delivery to complete.  Failure to do this
            // can cause clicks and other odd things with sound playback.

            int waittime = 0 ;
            while (bufferBusy)
            {
               try { Thread.currentThread().sleep(busywait) ; }
               catch (InterruptedException e) { }
               waittime += busywait ;
               if (waittime > busytimeout)
               {
        				time = System.currentTimeMillis() - createtime ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: Sent audio buffer " + chunk + ", timeout exceeds " + busytimeout +"ms, continuing.");
                  break ;
               }
            }
				data.clear();        
         }

         // Did we send MIDI data?
         
         setTimeoutStart() ;
         audioIsPlaying = true ;
         String lowercasename = name.toLowerCase() ;
         if (lowercasename.endsWith(".mid") || lowercasename.endsWith(".midi"))
            send("audioendmidi " + removeSpaces(name,"_") + " " + offset + " " + chunks) ;
         else   
            send("audioend " + removeSpaces(name,"_") + " " + offset + " " + chunks) ;
      }
      catch (FileNotFoundException e)
      {
         socketBusy = false ;
			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendAudio exception " + e.getMessage()) ;            
      }
      catch (Exception e) 
      { 
         socketBusy = false ;
			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: sendAudio exception " + e.getMessage()) ;   
         e.printStackTrace() ; 
      }
      finally
      {
         socketBusy = false ;         
         if (mf != null) mf.showStatus(null) ;
      }
   }

   
   // Binary messages have a header to identify if image, file, or sound data.
   // 0 = image, 1 = file, 2 = sound, 3 = clipped image with rectangle buffer.  
   // Images can have a dirty area rectangle.
   
   byte[] addHeader(byte[] header, byte[] message) 
   { return addHeader(header,new byte[0],message) ; }
   byte[] addHeader(byte[] header, byte[] buffer, byte[] message) 
   {
      byte[] combinedbuffer = new byte[header.length+buffer.length+message.length] ;
      System.arraycopy(header,0,combinedbuffer,0,header.length) ;
      System.arraycopy(buffer,0,combinedbuffer,header.length,buffer.length) ;
      System.arraycopy(message,0,combinedbuffer,header.length+buffer.length,message.length) ;
      return combinedbuffer ;
   }
   
   // On a server socket close request send a close image to the client and a 
   // close request to the client.  Server socket close requests occur when 
   // UltraKiss is terminated.
   
   public void closeWebSocket()
   {  
      if (processThread != null) processThread.interrupt() ;
      if (timeoutThread != null) timeoutThread.interrupt() ;
      if (!session.isOpen()) return ;
      try { Thread.currentThread().sleep(200) ; } catch (InterruptedException e) { }
      onMessage("image Images/KisekaeUltraKiss.png") ;
      try { Thread.currentThread().sleep(200) ; } catch (InterruptedException e) { }
      send("sendconsolelog") ;   // request console log file
      try { Thread.currentThread().sleep(200) ; } catch (InterruptedException e) { }
      Cursor cursor = Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR) ;
      String jsCursor = CursorNameMapper.getJavascriptCursorStyleCode(cursor.getName()) ;
      send("cursor " + jsCursor);
      try { Thread.currentThread().sleep(400) ; } catch (InterruptedException e) { }
      onMessage("close UltraKiss terminated.") ;
   }
   
   
   public static boolean isSessionOpen()
   {
      return (!sessions.isEmpty()) ;
   }
   
   public static void setTimeoutStart()
   {
      timeoutstart = new Date().getTime() ;      
   }
   
   public void sendFullScreen()
   {
      System.out.println("JettyWebSocketEndpoint: sendFullScreen()");
      ProcessThread.setFirst(true) ;      
   }
   
   public static String removeSpaces(String source, String sub)
   {
      if (source == null) return null ;
      return source.replaceAll(" ", sub) ;
   }
 
   
   /**
    * Inner class to animate screen captures.  This runs many times a second
    * to animate the client display.  
    */

   class ProcessThread extends Thread 
   {
      int delay = 100 ;  // screen capture period
      int iterations = 0 ;
      int screensent = 0 ;
      long totaltime = 0 ;
      long maxtime = 0 ;
      long mintime = 0 ;
      long time = 0 ;
      long lastfullscreen = 0 ;
      boolean error = false ;
      static boolean first = true ;
      static int firstcount = 2 ;
      int errors = 0 ;
      BufferedImage previousImage = null ;
      BufferedImage currentImage = null ;
      Rectangle dirtyArea = null ;
      
      @Override
      public void run()
      {
         // Wait a bit on startup.
         try { Thread.currentThread().sleep(500) ; }
         catch (InterruptedException e) { }
         
  			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: " + this.getName() + " starts."); 
         
         if (Kisekae.getMainFrame() == null)
         {
            int waittime = 0 ;
            int maxconnection = Kisekae.getMaxConnectionTime() ;
     			time = System.currentTimeMillis() - createtime ;
            System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: MainFrame is not yet available, waiting ..."); 
            while (Kisekae.getMainFrame() == null)
            {
               try { Thread.currentThread().sleep(delay) ; }
               catch (InterruptedException e) 
               { 
                  error = true ;
                  break ; 
               }   
               waittime += delay ;
               if (waittime > maxconnection)
               {
           			time = System.currentTimeMillis() - createtime ;
                  System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: MainFrame is not created, screen capture unable to continue ..."); 
                  error = true ;
                  break ;
               }
            }
            if (Kisekae.getMainFrame() != null)
            {
        			time = System.currentTimeMillis() - createtime ;
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: MainFrame established, continuing with screen capture ...");                
               try { Thread.currentThread().sleep(500) ; }
               catch (InterruptedException e) { }
            }
         }
                                     
         while (session != null && !error)
         {
				try 
            {
               iterations++ ;
      			time = System.currentTimeMillis() - createtime ;
               long starttime = System.currentTimeMillis() ;
					currentImage = ScreenCapture.captureScreenImage() ;
               int width = currentImage.getWidth() ;
               int height = currentImage.getHeight() ;
               
               // Send a full screen periodically to refresh the display.
               
               if (first || (time-lastfullscreen > 1000)) 
                  dirtyArea = new Rectangle(0,0,width,height) ;
               else
               {
                  try { dirtyArea = getDirtyRegion(previousImage, currentImage) ; }
                  catch (Exception e) { dirtyArea = new Rectangle(0,0,width,height) ; }
               }
               previousImage = currentImage ;
               
               // Draw any changed screen area.
               
               if (dirtyArea != null)
               {
                  int x = dirtyArea.x ;
                  int y = dirtyArea.y ;
                  int w = dirtyArea.width ;
                  int h = dirtyArea.height ;
                  BufferedImage clipped = currentImage.getSubimage(x,y,w,h) ;
                  ByteArrayOutputStream out = new ByteArrayOutputStream();
                  ImageIO.write(clipped, "png", out);
                  ByteBuffer buffer = ByteBuffer.allocate(16);
                  buffer.putInt(x);
                  buffer.putInt(y);
                  buffer.putInt(w);
                  buffer.putInt(h);
                  ByteBuffer byteBuffer = ByteBuffer.wrap(addHeader(clippedheader,buffer.array(),out.toByteArray()));
               
                  if (!socketBusy && Kisekae.getClientScreen()) 
                  {
                     screensent++ ;
                     socketBusy = true ;
                     session.sendBinary(byteBuffer, new Callback() 
                     {
                        @Override
                        public void succeed() {
                           // Handle success (optional)
                           socketBusy = false ;
                           if (first)
                           {
                              System.out.println("[" + time + "] "+"Full screen capture sent to client (" + width + "," + height + ")");
                              if (firstcount > 0) firstcount-- ;
                              if (firstcount <= 0) first = false ;
                           }
                           if (x != 0 || y != 0 || w != width || h != height)
                           {
                              if (OptionsDialog.getDebugWebSocket()) 
                                 System.out.println("[" + time + "] "+"clipped screen capture sent to client (" + x + "," + y + "," + w + "," + h + ")");
                           }
                           else
                           {
                              lastfullscreen = time ;
                              if (OptionsDialog.getDebugWebSocket()) 
                                 System.out.println("[" + time + "] "+"full screen capture sent to client (" + x + "," + y + "," + w + "," + h + ")");
                           }
                        }
                        @Override
                        public void fail(Throwable cause) {
                           // Failed to send screen capture to client, cause=DataFrame before fin==true                                   
                           errors++ ;
                           socketBusy = false ;
                           String reason = cause.getMessage() ;
                           if (reason == null) reason = "Unknown" ;
                           System.out.println("[" + time + "] "+"Failed to send screen capture to client, cause=" + reason);
                           System.out.println("[" + time + "] "+"Session is open? " + session.isOpen());
                           error = !session.isOpen() ; 
                        }
                     });
                  }
   					out.close();
   					byteBuffer.clear();
                  buffer.clear() ;
               }
               
               long endtime = System.currentTimeMillis() ;
               long time1 = endtime - starttime ;
               if (time1 > maxtime || maxtime == 0) maxtime = time1 ;
               if (time1 < mintime || mintime == 0) mintime = time1 ;
               totaltime += time1 ;
               sleep(delay) ;
				} 
            catch (InterruptedException e) 
            { break ; }               
            catch (AWTException e) 
            { 
      			time = System.currentTimeMillis() - createtime ;
               System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: screen capture exception " + e.getMessage()); 
            }
            catch (Exception e) 
            { error = true ; e.printStackTrace(); }
         }
         
         timeoutThread.interrupt() ;
         long averagetime = (iterations > 0) ? totaltime / iterations : 0 ;
         System.out.println("JettyWebSocketEndpoint: screen capture stops, average capture time="+averagetime+"ms");
         System.out.println("JettyWebSocketEndpoint: screen capture maxtime="+maxtime+"ms, mintime="+mintime+"ms");
         
         if (error)
         {
            String reason = Kisekae.getCaptions().getString("WebSocketException") + ", " +
               Kisekae.getCaptions().getString("SessionClosed") ;
            System.out.println("JettyWebSocketEndpoint: error reason=" + reason);
            Kisekae.exit() ;
         }
      }

      // Compare two screen captures to find the dirty part that needs a refresh.
      
      private static Rectangle getDirtyRegion(BufferedImage img1, BufferedImage img2) 
      {
         int minX = Integer.MAX_VALUE;
         int minY = Integer.MAX_VALUE;
         int maxX = Integer.MIN_VALUE;
         int maxY = Integer.MIN_VALUE;
         boolean hasChanges = false;

         for (int x = 0; x < img1.getWidth(); x++) 
         {
            for (int y = 0; y < img1.getHeight(); y++) 
            {
               if (img1.getRGB(x, y) != img2.getRGB(x, y)) 
               {
                  minX = Math.min(minX, x);
                  minY = Math.min(minY, y);
                  maxX = Math.max(maxX, x);
                  maxY = Math.max(maxY, y);
                  hasChanges = true;
               }
            }
         }

         if (!hasChanges) return null ;
         return new Rectangle(minX, minY, (maxX - minX + 1), (maxY - minY + 1)) ;
      }  
      
      // Request a full screen refresh.
      
      public static void setFirst(boolean b) { first = b ; }
   }
   
   /**
    * Inner class to maintain file upload attributes.  When we upload files
    * from the browser client to UltraKiss the data is stored in a temporary
    * file on the server.  When we receive the binary data we locate this
    * attribute object by the session key in order to get the output stream 
    * to write the data.
    */
   
   class FileUploadClass
   {
       public File file ;
       public FileOutputStream os ;
       
       FileUploadClass(File file, FileOutputStream os)
       {
          this.file = file ;
          this.os = os ;          
       }      
   }
 
   
   /**
    * Inner class to watch for an inactivity timeout.  Perform an orderly
    * shutdown on a timeout.
    */

   class TimeoutThread extends Thread 
   {
      private long lastduration = 0;

      @Override
      public void run()
      {     
  			time = System.currentTimeMillis() - createtime ;
         System.out.println("[" + time + "] "+"JettyWebSocketEndpoint: " + this.getName() + " starts."); 

         try 
         {
            while (true)
            {
               long timeoutend = new Date().getTime() ;
               if (timeoutstart == 0) timeoutstart = timeoutend ;
               long duration = timeoutend - timeoutstart ;
               
               // If we are in the midst of a lengthy INCLUDE file download
               // do not timeout.
               
               MainFrame mf = Kisekae.getMainFrame() ;
               Configuration config = (mf != null) ? mf.getConfig() : null ;
               FileLoader loader = (config != null) ? config.getLoader() : null ;
               if (loader != null && loader.isDownloading()) 
                  setTimeoutStart() ;             
               
               // If duration is increasing we may timeout.
               // If duration drops we had movement.
               
               if (duration < lastduration)
               {
                  if (warningsent) 
                  {
                     System.out.println("JettyWebSocketEndpoint: timeout cancelled.");
                     send("timeoutcancel") ;
                     timeout = timeout - (30 * 1000) ;  // restore timeout 
                  }
                  warningsent = false ;
               }
               lastduration = duration ;
               
               // If duration exceeds timeout value, show a warning prompt.
               
               if ((duration > timeout && Kisekae.isWebsocketDialog()) ||
                   (duration > timeout && !audioIsPlaying && !WebSearchFrame.isActivated())) 
               {
                  if (warningsent)
                  {
                     // request that client close the connection
                     send("timeout") ;
                     System.out.println("JettyWebSocketEndpoint: timeout UltraKiss terminated.");
                     MainFrame mainframe = Kisekae.getMainFrame() ;
                     if (mainframe != null) 
                     {
                 			Runnable runner = new Runnable()
                 			{ public void run() { mainframe.close() ; } } ;
                        javax.swing.SwingUtilities.invokeLater(runner) ; 
                     }
                     else
                     {
                        closeWebSocket() ;
                        exit(1) ;
                     }
                     return ;
                  }
                  System.out.println("JettyWebSocketEndpoint: sending timeout warning.");
                  send("timeoutalert") ;
                  warningsent = true ;
                  timeout = timeout + (30 * 1000) ;  // add 30 more seconds
               }
               sleep(1000) ; 
            }
         }
         catch (InterruptedException e) { }  
      }      
   }
}