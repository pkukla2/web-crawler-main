package utb.fai;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.text.html.parser.ParserDelegator;

public class App {

	public static void main(String[] args) {
		try {
			if (args.length < 1) {
				return;
			}
			int maxDepth = 2;
			int debugLevel = 0;
			try {
				if (args.length >= 2)
					maxDepth = Integer.parseInt(args[1]);
				if (args.length >= 3)
					debugLevel = Integer.parseInt(args[2]);
			} catch (Exception e) {
			}

			final int localMaxDepth = maxDepth;
			final int localDebugLevel = debugLevel;

			URI startUri = new URI(args[0].endsWith("/") ? args[0] : args[0] + "/");

			Set<URI> visitedURIs = ConcurrentHashMap.newKeySet();
			BlockingQueue<URIinfo> queue = new LinkedBlockingQueue<>();
			ConcurrentHashMap<String, Integer> wordCounts = new ConcurrentHashMap<>();

			ExecutorService executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
			AtomicInteger pending = new AtomicInteger(1);

			visitedURIs.add(startUri);
			queue.offer(new URIinfo(startUri, 0));

			final ParserDelegator parserProto = new ParserDelegator();

			while (pending.get() > 0 || !queue.isEmpty()) {
				URIinfo uifo = null;
				try {
					uifo = queue.poll(1, TimeUnit.SECONDS);
				} catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
					break;
				}
				if (uifo == null) {
					continue;
				}
				final URIinfo task = uifo;
				executor.submit(() -> {
					try {
						URLConnection conn = task.uri.toURL().openConnection();
						conn.setConnectTimeout(10000);
						conn.setReadTimeout(10000);
						String contentType = conn.getContentType();
						if (contentType == null || !contentType.toLowerCase(Locale.ROOT).contains("text/html")) {
							return;
						}
						String charset = null;
						String[] parts = contentType.split(";");
						for (String p : parts) {
							p = p.trim();
							if (p.toLowerCase(Locale.ROOT).startsWith("charset=")) {
								charset = p.substring(8).trim().replaceAll("\"", "");
								break;
							}
						}
						if (charset == null || charset.isEmpty())
							charset = "UTF-8";

						try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), charset))) {
							ParserCallback callback = new ParserCallback(task.uri, task.depth, localMaxDepth, visitedURIs, queue,
									pending, wordCounts, localDebugLevel);
							parserProto.parse(reader, callback, true);
						} catch (IllegalArgumentException iae) {
							try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
								ParserCallback callback = new ParserCallback(task.uri, task.depth, localMaxDepth, visitedURIs, queue,
										pending, wordCounts, localDebugLevel);
								parserProto.parse(reader, callback, true);
							} catch (Exception ignore) {
							}
						}
					} catch (Exception ex) {
					} finally {
						pending.decrementAndGet();
					}
				});
			}

			executor.shutdown();
			try {
				executor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
			}

			List<Map.Entry<String, Integer>> entries = new ArrayList<>(wordCounts.entrySet());
			entries.sort(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
					.thenComparing(Map.Entry::getKey));
			int limit = Math.min(20, entries.size());
			for (int i = 0; i < limit; i++) {
				Map.Entry<String, Integer> e = entries.get(i);
				System.out.println(e.getKey() + ";" + e.getValue());
			}
		} catch (Exception e) {
		}
	}

}
