package utb.fai;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;

class ParserCallback extends HTMLEditorKit.ParserCallback {

    URI pageURI;

    int depth = 0, maxDepth = 5;

    Set<URI> visitedURIs;

    BlockingQueue<URIinfo> foundURIsQueue;

    int debugLevel = 0;

    AtomicInteger pending;
    ConcurrentHashMap<String, Integer> wordCounts;

    ParserCallback(URI pageURI, int depth, int maxDepth, Set<URI> visitedURIs, BlockingQueue<URIinfo> foundURIsQueue,
            AtomicInteger pending, ConcurrentHashMap<String, Integer> wordCounts, int debugLevel) {
        this.pageURI = pageURI;
        this.depth = depth;
        this.maxDepth = maxDepth;
        this.foundURIsQueue = foundURIsQueue;
        this.visitedURIs = visitedURIs;
        this.pending = pending;
        this.wordCounts = wordCounts;
        this.debugLevel = debugLevel;
    }

    public void handleSimpleTag(HTML.Tag t, MutableAttributeSet a, int pos) {
        handleStartTag(t, a, pos);
    }

    public void handleStartTag(HTML.Tag t, MutableAttributeSet a, int pos) {
        URI uri;
        String href = null;
        if (depth <= maxDepth)
            if (t == HTML.Tag.A)
                href = (String) a.getAttribute(HTML.Attribute.HREF);
            else if (t == HTML.Tag.FRAME)
                href = (String) a.getAttribute(HTML.Attribute.SRC);
        if (href != null)
            try {
                uri = pageURI.resolve(href);
                if (!uri.isOpaque()) {
                    String scheme = uri.getScheme();
                    if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                        return;
                    }
                    boolean added = visitedURIs.add(uri);
                    if (added && depth < maxDepth) {
                        foundURIsQueue.offer(new URIinfo(uri, depth + 1));
                        pending.incrementAndGet();
                    }
                }
            } catch (Exception e) {
            }

    }

    public void handleText(char[] data, int pos) {
        String s = new String(data);
        s = s.toLowerCase(Locale.ROOT);
        String[] parts = s.split("\\P{L}+");
        for (String w : parts) {
            if (w == null || w.isEmpty())
                continue;
            wordCounts.merge(w, 1, Integer::sum);
        }
    }
}
