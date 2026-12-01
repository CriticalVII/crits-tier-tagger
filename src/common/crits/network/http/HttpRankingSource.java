package crits.network.http;

import crits.network.source.RankingSource;
import crits.ranking.Rankings;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;

public final class HttpRankingSource implements RankingSource {
    public static final URI ENDPOINT = URI.create("https://afritiers.co.za/api/players");
    public static final int MAX_BYTES = 4 * 1024 * 1024;
    private final HttpClient client;
    private final URI endpoint;
    private final Duration timeout;
    private final Clock clock;

    public HttpRankingSource() { this(ENDPOINT, Duration.ofSeconds(10), Clock.systemUTC()); }

    public HttpRankingSource(URI endpoint, Duration timeout, Clock clock) {
        this.endpoint = endpoint;
        this.timeout = timeout;
        this.clock = clock;
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Override
    public Rankings fetch() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                .header("Accept", "application/json")
                .header("Accept-Encoding", "gzip")
                .header("User-Agent", "AfriTiers-Tagger/1.0.0 (Minecraft 26.2)").GET().build();
        CompletableFuture<HttpResponse<byte[]>> pending = client.sendAsync(request, info -> {
            long length = info.headers().firstValueAsLong("Content-Length").orElse(0);
            return new LimitedSubscriber(length > MAX_BYTES ? 0 : MAX_BYTES);
        });
        try {
            HttpResponse<byte[]> response = pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() != 200) {
                Instant retry = (response.statusCode() == 429 || response.statusCode() == 503)
                        ? parseRetryAfter(response.headers().firstValue("Retry-After").orElse(""), clock.instant()) : null;
                throw new ApiException("API returned HTTP " + response.statusCode(), retry);
            }
            String type = response.headers().firstValue("Content-Type").orElse("");
            if (!type.toLowerCase(java.util.Locale.ROOT).contains("application/json")) {
                throw new ApiException("API did not return JSON", null);
            }
            byte[] body = response.body();
            String encoding = response.headers().firstValue("Content-Encoding").orElse("identity");
            if ("gzip".equalsIgnoreCase(encoding)) {
                try (var stream = new GZIPInputStream(new ByteArrayInputStream(body))) {
                    body = stream.readNBytes(MAX_BYTES + 1);
                } catch (IOException exception) {
                    throw new ApiException("API returned incomplete or invalid gzip data", null);
                }
                if (body.length > MAX_BYTES) throw new ApiException("API response exceeded 4 MiB after decompression", null);
            } else if (!"identity".equalsIgnoreCase(encoding)) {
                throw new ApiException("API returned an unsupported content encoding", null);
            }
            return Rankings.parse(new String(body, StandardCharsets.UTF_8));
        } catch (TimeoutException exception) {
            pending.cancel(true);
            throw new ApiException("API request timed out", null);
        } catch (InterruptedException exception) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw exception;
        } catch (ExecutionException exception) {
            String message = exception.getCause() instanceof ResponseTooLargeException
                    ? "API response exceeded 4 MiB" : "API connection closed or failed before the response completed";
            throw new ApiException(message, null);
        }
    }

    public static Instant parseRetryAfter(String value, Instant now) {
        try { return now.plusSeconds(Math.max(0, Long.parseLong(value.trim()))); }
        catch (RuntimeException ignored) {
            try { return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant(); }
            catch (RuntimeException invalidDate) { return null; }
        }
    }

    @Override public void close() { client.shutdownNow(); }

    private static final class ResponseTooLargeException extends IOException { }

    /** Cancel the subscription before an unbounded body can be accumulated. */
    static final class LimitedSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private final long limit;
        private long received;
        private Flow.Subscription subscription;
        private boolean done;

        LimitedSubscriber(long limit) { this.limit = limit; }
        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            delegate.onSubscribe(subscription);
        }
        @Override public void onNext(List<ByteBuffer> buffers) {
            if (done) return;
            for (ByteBuffer buffer : buffers) received += buffer.remaining();
            if (received > limit) {
                done = true;
                subscription.cancel();
                delegate.onError(new ResponseTooLargeException());
            } else delegate.onNext(buffers);
        }
        @Override public void onError(Throwable error) {
            if (!done) { done = true; delegate.onError(error); }
        }
        @Override public void onComplete() {
            if (!done) { done = true; delegate.onComplete(); }
        }
    }
}
