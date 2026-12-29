package com.wmiles.kisekaeultrakiss.Kisekae ;

// Title:        Kisekae UltraKiss
// Version:      3.4  (May 11, 2023)
// Copyright:    Copyright (c) 2002-2023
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



/**
* WebEditor class
*
* Purpose:
*
* This class extends a JEditorPane to ensure that setPage requests are only
* performed to URLs on our hosted web.  If the hosted variable is null then
* setPage requests can be performed to any URL.
*
*/

import java.io.* ;
import java.net.* ;
import javax.swing.* ;
import java.awt.Cursor ;


final class WebEditor extends JEditorPane
{
   private String hosted = null ;
   private String encoding = "" ;

    /**
     * Sets the current URL being displayed.  The content type of the
     * pane is set, and if the editor kit for the pane is
     * non-<code>null</code>, then
     * a new default document is created and the URL is read into it.
     * If the URL contains and reference location, the location will
     * be scrolled to by calling the <code>scrollToReference</code> 
     * method.  If the desired URL is not the one currently being
     * displayed, the <code>getStream</code> method is called to
     * give subclasses control over the stream provided.
     * <p>
     * This may load either synchronously or asynchronously
     * depending upon the document returned by the <code>EditorKit</code>.
     * If the <code>Document</code> is of type
     * <code>AbstractDocument</code> and has a value returned by 
     * <code>AbstractDocument.getAsynchronousLoadPriority</code>
     * that is greater than or equal to zero, the page will be
     * loaded on a separate thread using that priority.
     * <p>
     * If the document is loaded synchronously, it will be
     * filled in with the stream prior to being installed into
     * the editor with a call to <code>setDocument</code>, which
     * is bound and will fire a property change event.  If an
     * <code>IOException</code> is thrown the partially loaded
     * document will
     * be discarded and neither the document or page property
     * change events will be fired.  If the document is 
     * successfully loaded and installed, a view will be
     * built for it by the UI which will then be scrolled if 
     * necessary, and then the page property change event
     * will be fired.
     * <p>
     * If the document is loaded asynchronously, the document
     * will be installed into the editor immediately using a
     * call to <code>setDocument</code> which will fire a 
     * document property change event, then a thread will be
     * created which will begin doing the actual loading.  
     * In this case, the page property change event will not be 
     * fired by the call to this method directly, but rather will be 
     * fired when the thread doing the loading has finished.
     * Since the calling thread can not throw an <code>IOException</code>
     * in the event of failure on the other thread, the page 
     * property change event will be fired when the other 
     * thread is done whether the load was successful or not.
     * 
     * @param page the URL of the page
     * @exception IOException for a <code>null</code> or invalid
     *		page specification, or exception from the stream being read
     * @see #getPage
     * @beaninfo
     *  description: the URL used to set content
     *        bound: true
     *       expert: true
     */

   public void setPage(URL page) throws IOException
   {
      if (page == null) return ;
      String urlname = page.toExternalForm() ;
      if (!(urlname.startsWith("file:") || urlname.startsWith("jar:")))
         if (hosted != null && !urlname.startsWith(hosted))
            throw new IOException("URL not found, " + urlname) ;
      if (OptionsDialog.getDebugPortal())
         PrintLn.println("WebEditor: set page " + page.toString()) ;
      
      // Correct file URL where directory contains spaces that were encoded as %20
      
      if (urlname.startsWith("file:"))
      {
         String s = page.getPath() ;
         File f = new File(s) ;
         page = f.toURI().toURL() ;
      }
      super.setPage(page) ;
   }
   
   // If we are on a hosted site then we can only download sets from that site.
   // Otherwise, we can download from anywhere on the WWW.

// void setHosted(String s) { hosted = s ; }
   void setHosted(String s) { hosted = null ; }
/*
   protected InputStream getStream(URL page) throws IOException
   {
      URLConnection c = page.openConnection() ;
      // HTTP Response code 403 for URL
//      c.addRequestProperty("User-Agent", "UltraKiss");
      String contentType = c.getContentType() ;
      int i = contentType.indexOf("charset=") ;
      encoding = (i > 0) ? contentType.substring(i) : "" ;
      setContentType("text/html; " + encoding);
      InputStream is = c.getInputStream();     
      return is ;
   }
*/   
   
   // Required for SJIS in Java 18+
      @Override
   protected InputStream getStream(URL page) throws IOException
   {
      URLConnection c = page.openConnection() ;
      String contentType = c.getContentType() ;
      int i = (contentType != null) ? contentType.indexOf("charset=") : -1 ;
      
      if (i > 0) {
         encoding = contentType.substring(i) ;
      } else if (page.toExternalForm().toLowerCase().contains("kiss-wkp.com")) {
         encoding = "charset=" + java.nio.charset.Charset.forName("Shift_JIS").name() ;
      } else {
         encoding = "" ;
      }
      
      setContentType(encoding.isEmpty() ? "text/html" : "text/html; " + encoding) ;
      InputStream is = c.getInputStream() ;     
      return is ;
   }

   protected String getEncoding() { return encoding ; }
   
}
