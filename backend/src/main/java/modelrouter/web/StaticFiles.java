/**
 * File Name: StaticFiles.java
 * Description: Serves the files of one folder over HTTP: the chat page, and the generated media.
 */

package modelrouter.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Answers GET requests with the files of one folder.
 * The web server uses it twice: once for the chat page, once for the pictures and videos.
 */
final class StaticFiles implements HttpHandler {

    private static final int OK = 200;
    private static final int PARTIAL = 206;
    private static final int NOT_FOUND = 404;
    private static final int NO_BODY = -1;
    private static final String RANGE_UNIT = "bytes=";
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8",
            "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8",
            "svg", "image/svg+xml",
            "png", "image/png",
            "jpg", "image/jpeg",
            "webp", "image/webp",
            "mp4", "video/mp4");

    // The start of the addresses this handler answers, for example /media/.
    private final String prefix;
    // The folder the files are read from, as an absolute path.
    private final Path root;

    // The part of a file a browser asked for. A video player asks for a video piece by piece.
    private record Slice(int from, int to, boolean partial) {}

    /**
     * Create a handler for one folder.
     *
     * @param prefix the start of the addresses this handler answers, ending in a slash
     * @param root the folder the files are read from
     */
    StaticFiles(String prefix, Path root) {
        this.prefix = prefix;
        this.root = root.toAbsolutePath().normalize();
    }

    /**
     * Answer one request with a file, or with 404 if there is no such file in the folder.
     *
     * @param exchange the request and the way to answer it
     * @throws IOException if the answer cannot be written
     */
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Path file = fileFor(exchange);
            if (file == null) {
                exchange.sendResponseHeaders(NOT_FOUND, NO_BODY);
                return;
            }
            byte[] content = Files.readAllBytes(file);
            exchange.getResponseHeaders().set("Content-Type", typeOf(file));
            exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            Slice slice = sliceOf(exchange.getRequestHeaders().getFirst("Range"), content.length);
            if (slice.partial()) {
                exchange.getResponseHeaders().set("Content-Range",
                        "bytes " + slice.from() + "-" + slice.to() + "/" + content.length);
            }
            int length = slice.to() - slice.from() + 1;
            exchange.sendResponseHeaders(slice.partial() ? PARTIAL : OK,
                    length == 0 ? NO_BODY : length);
            if (length > 0) {
                exchange.getResponseBody().write(content, slice.from(), length);
            }
        }
    }

    /**
     * Find the file a request asks for.
     * The path is checked after it is resolved, so an address like /media/../../secret cannot
     * leave the folder.
     *
     * @param exchange the request
     * @return the file, or null if the request is not a GET for a file inside the folder
     */
    private Path fileFor(HttpExchange exchange) {
        if (!"GET".equals(exchange.getRequestMethod())) {
            return null;
        }
        String name = exchange.getRequestURI().getPath().substring(prefix.length());
        try {
            Path file = root.resolve(name.isEmpty() ? "index.html" : name).normalize();
            return file.startsWith(root) && Files.isRegularFile(file) ? file : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * Work out which bytes to send for a Range header such as "bytes=0-1023" or "bytes=500-".
     *
     * @param range the header, or null if the browser wants the whole file
     * @param size the size of the file
     * @return the part to send; the whole file if the header is missing or not understood
     */
    private static Slice sliceOf(String range, int size) {
        Slice whole = new Slice(0, size - 1, false);
        if (range == null || !range.startsWith(RANGE_UNIT) || size == 0) {
            return whole;
        }
        String[] ends = range.substring(RANGE_UNIT.length()).split("-", 2);
        if (ends.length < 2 || ends[0].isEmpty()) {
            return whole;
        }
        try {
            int from = Integer.parseInt(ends[0]);
            int to = ends[1].isEmpty() ? size - 1 : Math.min(Integer.parseInt(ends[1]), size - 1);
            return from <= to ? new Slice(from, to, true) : whole;
        } catch (NumberFormatException e) {
            return whole;
        }
    }

    /**
     * Choose the Content-Type for a file from its extension.
     *
     * @param file the file
     * @return the media type, for example video/mp4
     */
    private static String typeOf(Path file) {
        String name = file.toString();
        String extension = name.substring(name.lastIndexOf('.') + 1);
        return TYPES.getOrDefault(extension, "application/octet-stream");
    }

}
