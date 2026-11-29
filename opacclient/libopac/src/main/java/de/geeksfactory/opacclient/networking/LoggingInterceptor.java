package de.geeksfactory.opacclient.networking;

import java.io.IOException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

class LoggingInterceptor implements Interceptor {

    private static final Logger LOGGER = Logger.getLogger(LoggingInterceptor.class.getName());

    @Override public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();

        String cd = cookies("\nCookie ", request.headers("Cookie"));
        LOGGER.log(Level.INFO, String.format("OkHttp - Sending %s-request %s%s",
                request.method(), request.url(), cd));
                // request.method(), request.url(), request.headers()));
        Response response = chain.proceed(request);

        String scd = cookies("\nset-cookies ", response.headers("set-cookie"));
        LOGGER.log(Level.INFO, String.format("OkHttp - Received response code=%d for %s%s",
                response.code(), response.request().url(), scd));

        return response;
    }

    private String cookies(String prefix, List<String> cl) {
        if( (cl == null) || cl.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(prefix);
        for (String c : cl) {
            sb.append(c);
            sb.append(",");
        }
        sb.setLength(sb.length()-1);
        return sb.toString();
    }
}
