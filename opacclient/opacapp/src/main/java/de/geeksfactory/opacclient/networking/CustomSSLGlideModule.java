package de.geeksfactory.opacclient.networking;

import android.content.Context;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.integration.okhttp3.OkHttpUrlLoader;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.module.AppGlideModule;

import java.io.IOException;
import java.io.InputStream;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;

import androidx.annotation.NonNull;
import de.geeksfactory.opacclient.frontend.adapter.AccountAdapter;
import okhttp3.OkHttpClient;


@GlideModule
public class CustomSSLGlideModule extends AppGlideModule {
    @Override
    public void applyOptions(Context context, GlideBuilder builder) {

    }

    @Override
    public void registerComponents(@NonNull Context context, @NonNull Glide glide,
            @NonNull Registry registry) {
        try {
            KeyStore keyStore = new AndroidHttpClientFactory().getKeyStore();

            SSLContext sslContext = SSLContext.getInstance("TLS");
            AdditionalKeyStoresSSLSocketFactory.AdditionalKeyStoresTrustManager
                    trustManager =
                    new AdditionalKeyStoresSSLSocketFactory.AdditionalKeyStoresTrustManager(
                            keyStore);
            sslContext.init(null, new TrustManager[]{trustManager}, null);

            OkHttpClient client = new OkHttpClient.Builder()
                    .sslSocketFactory(sslContext.getSocketFactory(), trustManager)
                    .build();
            OkHttpUrlLoader.Factory factory = new OkHttpUrlLoader.Factory(client);
            registry.prepend(GlideUrl.class, InputStream.class, factory);

            registry.prepend(String.class, InputStream.class,
                    new AccountAdapter.ISBNToolsUrlLoader.Factory());
        } catch (KeyStoreException | IOException | NoSuchAlgorithmException |
                CertificateException | KeyManagementException e) {
            throw new RuntimeException(e);
        }

    }

    @Override
    public boolean isManifestParsingEnabled() {
        return false;
    }
}
