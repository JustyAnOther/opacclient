package de.geeksfactory.opacclient.apis;

import org.apache.http.NameValuePair;
import org.apache.http.message.BasicNameValuePair;
import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.HttpCookie;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.geeksfactory.opacclient.apis.OpacApi.MultiStepResult.Status;
import de.geeksfactory.opacclient.i18n.StringProvider;
import de.geeksfactory.opacclient.networking.HttpClientFactory;
import de.geeksfactory.opacclient.networking.NotReachableException;
import de.geeksfactory.opacclient.objects.Account;
import de.geeksfactory.opacclient.objects.AccountData;
import de.geeksfactory.opacclient.objects.AccountItem;
import de.geeksfactory.opacclient.objects.Copy;
import de.geeksfactory.opacclient.objects.Detail;
import de.geeksfactory.opacclient.objects.DetailedItem;
import de.geeksfactory.opacclient.objects.Filter;
import de.geeksfactory.opacclient.objects.Filter.Option;
import de.geeksfactory.opacclient.objects.LentItem;
import de.geeksfactory.opacclient.objects.Library;
import de.geeksfactory.opacclient.objects.ReservedItem;
import de.geeksfactory.opacclient.objects.SearchRequestResult;
import de.geeksfactory.opacclient.objects.SearchResult;
import de.geeksfactory.opacclient.objects.SearchResult.MediaType;
import de.geeksfactory.opacclient.searchfields.DropdownSearchField;
import de.geeksfactory.opacclient.searchfields.SearchField;
import de.geeksfactory.opacclient.searchfields.SearchQuery;
import de.geeksfactory.opacclient.searchfields.TextSearchField;
import okhttp3.FormBody;
import okhttp3.Response;

public class Adis extends OkHttpBaseApi implements OpacApi {

    private static final Logger LOGGER = Logger.getLogger(Adis.class.getName());

    protected static final String DATA_DISABLE_WHEN_SELECTED = "disableWhenSelected";
    protected static final String DATA_GROUP = "group";
    protected static HashMap<String, MediaType> types = new HashMap<>();

    static {
        types.put("Buch", MediaType.BOOK);
        types.put("Band", MediaType.BOOK);
        types.put("DVD-ROM", MediaType.CD_SOFTWARE);
        types.put("CD-ROM", MediaType.CD_SOFTWARE);
        types.put("Medienkombination", MediaType.PACKAGE);
        types.put("DVD-Video", MediaType.DVD);
        types.put("DVD", MediaType.DVD);
        types.put("Noten", MediaType.SCORE_MUSIC);
        types.put("Konsolenspiel", MediaType.GAME_CONSOLE);
        types.put("Spielkonsole", MediaType.GAME_CONSOLE);
        types.put("CD", MediaType.CD);
        types.put("MP3-CD", MediaType.CD);
        types.put("MP3", MediaType.CD);
        types.put("Zeitschrift", MediaType.MAGAZINE);
        types.put("Zeitschriftenheft", MediaType.MAGAZINE);
        types.put("Zeitung", MediaType.NEWSPAPER);
        types.put("Beitrag E-Book", MediaType.EBOOK);
        types.put("Elektronische Ressource", MediaType.EBOOK);
        types.put("E-Book", MediaType.EBOOK);
        types.put("Karte", MediaType.MAP);
        types.put("E-Ressource", MediaType.EBOOK);
        types.put("Munzinger", MediaType.EBOOK);
        types.put("E-Audio", MediaType.EAUDIO);
        types.put("Blu-Ray", MediaType.BLURAY);
        types.put("Blu-ray Disc", MediaType.BLURAY);
    }

    protected String opac_url = "";
    protected JSONObject data;
    protected Library library;
    protected int s_requestCount = 0;
    protected String s_service;
    protected String s_sid;
    protected List<String> s_exts;
    protected String s_alink;
    protected List<NameValuePair> s_pageform;
    protected int s_lastpage;
    protected Document s_reusedoc;
    protected String s_nextbutton = "$Toolbar_5";
    protected String s_previousbutton = "$Toolbar_4";
    protected List<NameValuePair> advancedSearchFormBody = null;
    protected boolean accountFormOldstyle = false;
    protected List<NameValuePair> accountFormBody = null;

    public static Map<String, List<String>> getQueryParams(String url) {
        try {
            Map<String, List<String>> params = new HashMap<>();
            String[] urlParts = url.split("\\?");
            if (urlParts.length > 1) {
                String query = urlParts[1];
                for (String param : query.split("&")) {
                    String[] pair = param.split("=");
                    String key = URLDecoder.decode(pair[0], "UTF-8");
                    String value = "";
                    if (pair.length > 1) {
                        value = URLDecoder.decode(pair[1], "UTF-8");
                    }

                    List<String> values = params.get(key);
                    if (values == null) {
                        values = new ArrayList<>();
                        params.put(key, values);
                    }
                    values.add(value);
                }
            }

            return params;
        } catch (UnsupportedEncodingException ex) {
            throw new AssertionError(ex);
        }
    }

    public Document htmlGet(String url) throws
            IOException {
        final String methodName = "htmlGet ";

        logInfo("%s %s - %s", methodName, s_requestCount, url);

        if (!url.contains("requestCount") && s_requestCount >= 0) {
            url = url + (url.contains("?") ? "&" : "?") + "requestCount="
                    + s_requestCount;
        }

        String html = httpGet(url, getDefaultEncoding());

        return parseHtml(methodName, url, html);
    }

    public Document htmlPost(String url, List<NameValuePair> data, boolean addJessionidToUrl)
            throws IOException {
        final String methodName = "htmlPost";

        // befindet sich requestCount in data?
        boolean rcf = false;    // zunächst Default: Nein
        for (NameValuePair nv : data) {
            if (nv.getName().equals("requestCount")) {
                // Ja
                rcf = true;
                break;
            }
        }
        if (rcf) {
            logInfo("%s - %s", methodName, url);
        } else {
            logInfo("%s %s - %s", methodName, s_requestCount, url);
            // requestCount aus s_requestCount setzen/überschreiben
            data.add(new BasicNameValuePair("requestCount", s_requestCount + ""));
        }

        // Logging von $Toolbar
        if (LOGGER.isLoggable(Level.FINE)) {
            StringBuffer sb = new StringBuffer();
            for (NameValuePair nv : data) {
                if (nv.getName().startsWith("$Toolbar")) {
                    sb.append(nv.getName());
                    sb.append("=");
                    sb.append(nv.getValue());
                    sb.append(",");
                }
            }
            if(sb.length()>0) {
                sb.setLength(sb.length()-1);
                logInfo("%s - %s", methodName, sb.toString());
            } else {
                logInfo("%s - %s", methodName, "no $Toolbar...");
            }
        }

        // data in FormBody(.Builder) übernehmen
        FormBody.Builder builder = new FormBody.Builder();
        for (NameValuePair nvp : data) {
            builder.add(nvp.getName(), nvp.getValue());
        }

        addJessionidToUrl = false;
        if (addJessionidToUrl) {
            url += ";jsessionid=";
            url += s_sid;
        } else {
            if (url.contains("%s")) {
                url = String.format(url, "/_" + s_sid);
            }
        }
        String html = httpPost(url, builder.build(), getDefaultEncoding());

        // html-String nach Jsoup-Document parsen
        return parseHtml(methodName, url, html);
    }

    private Document parseHtml(String methodName, String url, String html) {
        Document doc = Jsoup.parse(html);

        // title und h1-Überschrift loggen
        if (LOGGER.isLoggable(Level.INFO)) {
            Elements elements = doc.select("title");
            String title = ( (elements.size() > 0) ? elements.first().text(): "-");
            elements = doc.select("h1");
            String h1 = ( (elements.size() > 0) ? elements.get(elements.size()-1).text(): "-");
            logInfo("%s Result - title/h1: %s/%s", methodName, title, h1);
        }

        // s_requestCount aus Antwort setzen
        setRequestCount(doc);

        doc.setBaseUri(url);

        return doc;
    }

    private boolean setRequestCount(Document doc) {
        Pattern patRequestCount = Pattern
                .compile("requestCount=([0-9]+)");
        for (Element a : doc.select("a")) {
            Matcher objid_matcher = patRequestCount.matcher(a.attr("href"));
            if (objid_matcher.find()) {
                s_requestCount = Integer.parseInt(objid_matcher.group(1));
                return true;
            }
        }
        return false;
    }

    private boolean find_sid(Response response) {
        List<HttpCookie> cookies = new ArrayList<>();
        List<String> setCookies = response.headers("set-cookie");
        if ((setCookies != null) && !setCookies.isEmpty()) {
            logInfo("find_sid - setCookies = %s", setCookies);
            for (String cookie : setCookies) {
                logInfo("find_sid - cookie = %s", cookie);
                String[] ca = cookie.split("[;= ]");
                for (String c : ca) {
                    logFine("split: %s", c);
                }
                cookies.addAll(HttpCookie.parse(cookie));
            }
        }
        for (HttpCookie c: cookies ) {
            logInfo("find_sid - HttpCookie = %s", c);
            if ("_sid".equals(c.getName())) {
                s_sid = c.getValue();
                return true;
            }
        }
        return false;
    }

    private void logFineHeader(Response response) {
        if ((response != null) && LOGGER.isLoggable(Level.FINE)) {
            for (String name : response.headers().names()) {
                StringBuilder sb = new StringBuilder("_start() - ");
                String value = response.header(name);
                sb.append(name);
                sb.append("=");
                if (value == null) {
                    sb.append("null");
                } else {
                    sb.append(value);
                }
                logFine(sb.toString());
            }
        }
    }

    private void _start() throws IOException, OpacErrorException {
        try {
            s_requestCount = -1;
            s_exts = null;
            s_service = null;
            logInfo("_start - opac_url = %s, startparams = %s", opac_url, data.getString("startparams"));
            final String url = "https://stadtbibliothek-stuttgart.de/aDISWeb/app/opac";
            Response response = httpGetHead(url, true);
            if (response != null) {
                logFineHeader(response);
                find_sid(response);
            }

            String html = response.body().string();
            Document doc = parseHtml("_start", url, html);
            /*
            LOGGER.info("startparams = " + data.getString("startparams"));
            Document doc = htmlGet(opac_url + "?" + data.getString("startparams"));

            if (doc.select(".msgpage").size() > 0) {
                throw new OpacErrorException(doc.select(".msgpage").text());
            }

            Pattern padSid = Pattern
                    .compile(".*;jsessionid=([0-9A-Fa-f]+)[^0-9A-Fa-f].*");
            for (Element navitem : doc
                    .select("#unav li a, #hnav li a, .tree_ul li a, a.search-adv")) {
                // Düsseldorf uses a custom layout where the navbar is .tree_ul
                // in Stuttgart, the navbar is #hnav and advanced search is linked outside the
                // navbar as .search-adv-repeat
                if (navitem.attr("href").contains("service=")) {
                    s_service = getQueryParams(navitem.attr("href")).get(
                            "service").get(0);
                }
                if (navitem.text().contains("Erweiterte Suche")) {
                    s_exts = getQueryParams(navitem.attr("href")).get("sp");
                }
                Matcher objid_matcher = padSid.matcher(navitem.attr("href"));
                if (objid_matcher.matches()) {
                    s_sid = objid_matcher.group(1);
                    LOGGER.info("s_sid from matcher = " + s_sid);
                }
            }
            */

            // Old OPACs (eg Nürnberg in Dec 21) have an <a> link to the account form
            // New OPACs (eg Zürich in Dec 21) have a button instead
            for (Element navitem : doc.select("#unav li a, #hnav li a, .tree_ul li a")) {
                if (navitem.attr("href").contains("sp=SBK")) {
                    accountFormOldstyle = true;
                    break;
                }
            }
            updatePageform(doc);
            if (!accountFormOldstyle) {
                List<NameValuePair> nvpairs_a = new ArrayList(s_pageform);
                nvpairs_a.add(new BasicNameValuePair("$ScriptButton_hidden", "BK"));
                nvpairs_a.add(new BasicNameValuePair("selected", "ZTEXT       *SBK"));
                accountFormBody = nvpairs_a;
            }

            if (s_exts == null && doc.select("input.search-adv").size() > 0) {
                // Advanced search does not exist in menu, use account menu item to get s_exts.
                // advanced search is accessed through a HTTP POST.
                // example: HfM Karlsruhe.
                for (Element navitem : doc.select("#unav li a, #hnav li a, .tree_ul li a")) {
                    if (navitem.text().contains("Konto")) {
                        s_exts = getQueryParams(navitem.attr("href")).get("sp");
                        break;
                    }
                }

                Element input = doc.select("input.search-adv").first();
                List<NameValuePair> nvpairs = new ArrayList(s_pageform);
                nvpairs.add(new BasicNameValuePair(input.attr("name"), input.attr("value")));
                advancedSearchFormBody = nvpairs;
            }
            s_pageform = null;
            if (s_exts == null) {
                s_exts = Collections.singletonList("SS6");
            }

        } catch (Exception e) {
//        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
        super.start();
    }

    @Override
    public void start() throws IOException {
        try {
            _start();
        } catch (OpacErrorException e) {
            throw new IOException("Failed to start");
        }
    }

    private Document getAdvancedSearchDoc() throws IOException {
        if (advancedSearchFormBody != null) {
            return htmlPost(opac_url, advancedSearchFormBody, true);
        } else {
            return htmlGet(opac_url + ";jsessionid=" + s_sid + "?service="
                    + s_service + getSpParams());
        }
    }

    @Override
    protected String getDefaultEncoding() {
        return "UTF-8";
    }

    @Override
    public SearchRequestResult search(List<SearchQuery> queries)
            throws IOException, OpacErrorException {
        _start();
        // TODO: There are also libraries with a different search form,
        // s_exts=SS2 instead of s_exts=SS6
        // e.g. munich. Treat them differently!
        Document doc = getAdvancedSearchDoc();

        int dropdownTextCount = 0;
        int totalCount = 0;
        List<NameValuePair> nvpairs = new ArrayList<>();
        Set<String> groups = new HashSet<>();
        for (SearchQuery query : queries) {
            if (!query.getValue().equals("")) {
                totalCount++;

                SearchField field = query.getSearchField();
                if (field instanceof DropdownSearchField) {
                    doc.select("select#" + query.getKey())
                       .val(query.getValue());
                    if (field.getData() != null) {
                        if (field.getData().has(DATA_DISABLE_WHEN_SELECTED)) {
                            String id = field.getData().optString(DATA_DISABLE_WHEN_SELECTED);
                            doc.select("#" + id).removeAttr("checked");
                        }
                        if (field.getData().has(DATA_GROUP)) {
                            String group = field.getData().optString(DATA_GROUP);
                            if (groups.contains(group)) {
                                throw new OpacErrorException(stringProvider
                                        .getString(StringProvider.COMBINATION_NOT_SUPPORTED));
                            } else {
                                groups.add(group);
                            }
                        }
                    }
                    continue;
                }

                if (field instanceof TextSearchField && field.getData() != null &&
                        !field.getData().optBoolean("selectable", true) &&
                        doc.select("#" + query.getKey()).size() > 0) {
                    doc.select("#" + query.getKey())
                       .val(query.getValue());
                    continue;
                }

                dropdownTextCount++;

                if (s_exts.get(0).equals("SS2") || (field.getData() != null &&
                        !field.getData().optBoolean("selectable", true))) {
                    doc.select("input#" + query.getKey()).val(query.getValue());
                } else {
                    if (doc.select("select#SUCH01_1").size() == 0 &&
                            doc.select("input[data-fld=FELD01_" + dropdownTextCount + "], input[fld=FELD01_\" + dropdownTextCount + \"]").size() > 0) {
                        // Hack needed for Nürnberg
                        doc.select("input[data-fld=FELD01_" + dropdownTextCount + "], input[fld=FELD01_\" + dropdownTextCount + \"]").first()
                           .previousElementSibling().val(query.getKey());
                        doc.select("input[data-fld=FELD01_" + dropdownTextCount + "], input[fld=FELD01_\" + dropdownTextCount + \"]")
                           .val(query.getValue());
                    } else {
                        doc.select("select#SUCH01_" + dropdownTextCount).val(query.getKey());
                        doc.select("input#FELD01_" + dropdownTextCount
                                + ", input[data-fld=FELD01_" + dropdownTextCount + "input[fld=FELD01_\" + dropdownTextCount + \"]]").val(query.getValue());
                    }
                }

                if (dropdownTextCount > 4) {
                    throw new OpacErrorException(stringProvider.getQuantityString(
                            StringProvider.LIMITED_NUM_OF_CRITERIA, 4, 4));
                }
            }
        }

        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !("checkbox".equals(input.attr("type")) && !input.hasAttr("checked"))
                    && !"".equals(input.attr("name"))) {
                nvpairs.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        nvpairs.add(new BasicNameValuePair("$Toolbar_0.x", "1"));
        nvpairs.add(new BasicNameValuePair("$Toolbar_0.y", "1"));

        if (totalCount == 0) {
            throw new OpacErrorException(
                    stringProvider.getString(StringProvider.NO_CRITERIA_INPUT));
        }

        Document docresults = htmlPost(opac_url, nvpairs, true);

        return parse_search_wrapped(docresults, 1);
    }

    private String getSpParams() {
        return getSpParams(null);
    }

    private String getSpParams(String overrideSecond) {
        if (overrideSecond != null && s_exts.size() == 1) {
            return "&sp=" + overrideSecond;
        }

        StringBuilder builder = new StringBuilder();
        int i = 0;
        for (String sp : s_exts) {
            builder.append("&sp=");
            if (i == 1 && overrideSecond != null) {
                builder.append(overrideSecond);
            } else {
                builder.append(sp);
            }
            i++;
        }
        return builder.toString();
    }

    public class SingleResultFound extends Exception {
    }

    protected SearchRequestResult parse_search_wrapped(Document doc, int page) throws IOException, OpacErrorException {
        try {
            return parse_search(doc, page);
        } catch (SingleResultFound e) {
            // Zurück zur Trefferliste
            List<NameValuePair> nvpairs = new ArrayList<>();
            for (Element input : doc.select("input, select")) {
                if (!"image".equals(input.attr("type"))
                        && !"submit".equals(input.attr("type"))
                        && !"".equals(input.attr("name"))) {
                    nvpairs.add(new BasicNameValuePair(input.attr("name"), input
                            .attr("value")));
                }
            }
            nvpairs.add(new BasicNameValuePair("$Toolbar",  "0"));

            doc  = htmlPost(opac_url, nvpairs, true);

            try {
                return parse_search(doc, page);
            } catch (SingleResultFound e1) {
                throw new NotReachableException();
            }
        }
    }

    private String getNameToolbarTrefferListe(Document doc) {
        if (doc.select("[id^=Toolbar_][title*=Trefferliste]").size() > 0) {
            // In Stuttgart, "Trefferliste" is Nr. 5, in Zurich its Nr. 1. Ofen, 0 ("back") works as well.
            return doc.select("[id^=Toolbar_][title*=Trefferliste]").first().attr("name");
        }
        return "$Toolbar_0";
    }

    private String getNameToolbarFirstPage(Document doc) throws OpacErrorException {
        if (doc.select("[id^=Toolbar_][title*=Beginn], [id^=Toolbar_][title*=Anfang]").size() > 0) {
            return doc.select("[id^=Toolbar_][title*=Begin], [id^=Toolbar_][title*=Anfang]").first()
                      .attr("name");
        }
        if (stringProvider != null) { // null is check just to make tests work!
            throw new OpacErrorException(stringProvider.getString(StringProvider.INTERNAL_ERROR));
        } else {
            return "";
        }
    }

    private SearchRequestResult parse_search(Document doc, int page)
            throws OpacErrorException, SingleResultFound {

        if (doc.select(".message h1, .msgpage h1").size() > 0
                && doc.select("#right #R06").size() == 0) {
            throw new OpacErrorException(doc.select(".message h1, .msgpage h1").text());
        }
        if (doc.select("#OPACLI").text().contains("nicht gefunden")) {
            throw new OpacErrorException(
                    stringProvider.getString(StringProvider.NO_RESULTS));
        }

        int total_result_count = -1;
        List<SearchResult> results = new ArrayList<>();

        if (doc.select("#R06").size() > 0) {
            Pattern patNum = Pattern
                    .compile(".*Treffer: .* von ([0-9]+)[^0-9]*");
            Matcher matcher = patNum.matcher(doc.select("#R06").text()
                                                .trim());
            if (matcher.matches()) {
                total_result_count = Integer.parseInt(matcher.group(1));
            } else if (doc.select("#R06").text().trim().endsWith("Treffer: 1")) {
                total_result_count = 1;
            }
        }

        if (doc.select("#R03").size() == 1
                && doc.select("#R03").text().trim()
                      .endsWith("Treffer: 1")) {
            throw new SingleResultFound();
        }

        // Selectoren festlegen
        final String selector_row = ".rList li.rList_even, .rList li.rList_odd";
        final String selector_link = ".rList_titel a";
        final String selector_text = ".rList_name";
        final String selector_img = ".rlist_icon img, .rList_titel img, .rList_medium .icon, .rList_availability .icon, .rList_img img";
        final String selector_num = ".rList_num";

        // Pattern für Id und Zähler initialisieren
        Pattern patId = Pattern
//                .compile("javascript:.*htmlOnLink\\('([0-9A-Za-z]+)'\\)");
                .compile("&sp=S([^&]+)");
        int nr = 1;
        // Schleife über alle Treffern/rows (an Hand selector_row)
        for (Element tr : doc.select(selector_row)) {
            SearchResult res = new SearchResult();

            Element innerElem = tr.select(selector_link).first();
            innerElem.select("img").remove();
            String descr = innerElem.html();

            for (Element n : tr.select(selector_text)) {
                String t = n.text().replace("\u00a0", " ").trim();
                if (t.length() > 0) {
                    descr += "<br />" + t.trim();
                }
            }

            res.setInnerhtml(descr);

            try {
                res.setNr(Integer.parseInt(tr.select(selector_num).text().trim()));
            } catch (NumberFormatException e) {
                res.setNr(nr);
            }

            final String href = innerElem.attr("href");
            Matcher matcher = patId.matcher(href);
            if (matcher.find()) {
                res.setId(page + "!" + matcher.group(1));
            }

            for (Element img : tr.select(selector_img)) {
                String ttext = img.attr("title");
                String src = img.attr("abs:src");
                if (types.containsKey(ttext)) {
                    res.setType(types.get(ttext));
                } else if (ttext.contains("+")
                        && types.containsKey(ttext.split("\\+")[0].trim())) {
                    res.setType(types.get(ttext.split("\\+")[0].trim()));
                } else if (ttext.matches(".*ist verf.+gbar") ||
                        ttext.contains("is available") ||
                        ttext.contains("ist ausleihbar") ||
                        img.attr("href").contains("verfu_ja")) {
                    res.setStatus(SearchResult.Status.GREEN);
                } else if (ttext.matches(".*nicht verf.+gbar") ||
                        ttext.contains("not available") ||
                        ttext.contains("nicht ausleihbar") ||
                        img.attr("href").contains("verfu_nein")) {
                    res.setStatus(SearchResult.Status.RED);
                }
            }

            if (tr.select(".rList_cover img").size() > 0) {
                String url = tr.select(".rList_cover img").first().absUrl("data-src");
                if (url != null && !url.equals("")) res.setCover(url);
            }

            results.add(res);
            nr++;
        }

        updatePageform(doc);
        s_lastpage = page;

        String nextButton =
                doc.select("input[title=nächster], input[title=Vorwärts blättern]").attr("name");
        String previousButton =
                doc.select("input[title=nächster], input[title=Rückwärts blättern]").attr("name");
        if (!nextButton.equals("")) s_nextbutton = nextButton;
        if (!previousButton.equals("")) s_previousbutton = previousButton;

        return new SearchRequestResult(results, total_result_count, page);
    }

    @Override
    public void init(Library library, HttpClientFactory httpClientFactory, boolean debug) {
        super.init(library, httpClientFactory, debug);
        super.setHttpLoggingEnabled(true);
        this.library = library;
        this.data = library.getData();
        try {
            this.opac_url = data.getString("baseurl");
            logInfo("%s - baseurl = %s, startparams = %s", "init",  opac_url, data.getString("startparams"));
            this.opac_url = "https://stadtbibliothek-stuttgart.de/aDISWeb%s/app";
            // s.opac_url = "https://stadtbibliothek-stuttgart.de/aDISWeb/_" + s_sid + "/app";
            logInfo("%s - this.opac_url = %s", "init",  opac_url);
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public SearchRequestResult filterResults(Filter filter, Option option)
            throws IOException {
        throw new UnsupportedOperationException();
    }

    @Override
    public SearchRequestResult searchGetPage(int page) throws IOException,
            OpacErrorException {
        SearchRequestResult res = null;
        while (page != s_lastpage) {
            List<NameValuePair> nvpairs = s_pageform;
            int i = 0;
            List<Integer> indexes = new ArrayList<>();
            for (NameValuePair np : nvpairs) {
                if (np.getName().contains("$Toolbar_")) {
                    indexes.add(i);
                }
                i++;
            }
            for (int j = indexes.size() - 1; j >= 0; j--) {
                nvpairs.remove((int) indexes.get(j));
            }
            int p;
            if (page > s_lastpage) {
                nvpairs.add(new BasicNameValuePair(s_nextbutton + ".x", "1"));
                nvpairs.add(new BasicNameValuePair(s_nextbutton + ".y", "1"));
                p = s_lastpage + 1;
            } else {
                nvpairs.add(new BasicNameValuePair(s_previousbutton + ".x", "1"));
                nvpairs.add(new BasicNameValuePair(s_previousbutton + ".y", "1"));
                p = s_lastpage - 1;
            }

            Document docresults = htmlPost(opac_url, nvpairs, true);
            res = parse_search_wrapped(docresults, p);
        }
        return res;
    }

    @Override
    public DetailedItem getResultById(String id, String homebranch)
            throws IOException, OpacErrorException {

        Document doc;
        List<NameValuePair> nvpairs;

        if (id == null && s_reusedoc != null) {
            doc = s_reusedoc;
        } else if (id.startsWith("http")) {
            return parseResult(id, htmlGet(id));
        } else {
            if (id.contains("!")) {
                String[] split = id.split("!");
                int page = Integer.parseInt(split[0]);
                // first go to correct page
                searchGetPage(page);
                id = split[1];
            }

            nvpairs = s_pageform;
            int i = 0;
            List<Integer> indexes = new ArrayList<>();
            for (NameValuePair np : nvpairs) {
                if (np.getName().contains("$Toolbar_")
                        || np.getName().contains("selected")) {
                    indexes.add(i);
                }
                i++;
            }
            for (int j = indexes.size() - 1; j >= 0; j--) {
                nvpairs.remove((int) indexes.get(j));
            }
            nvpairs.add(new BasicNameValuePair("selected", "ZTEXT       " + id));
            doc = htmlPost(opac_url, nvpairs, true);
        }

        reset(doc);

        return parseResult(id, doc);
    }

    private void reset(Document doc) throws IOException, OpacErrorException {
        // performs a "reset",
        //  i.e. goes back from a detail page to the first page of the results list
        List<NameValuePair> nvpairs;
        updatePageform(doc);

        // Reset step 1: go back to results list
        nvpairs = s_pageform;
        String name = getNameToolbarTrefferListe(doc);
        nvpairs.add(new BasicNameValuePair(name + ".x", "1"));
        nvpairs.add(new BasicNameValuePair(name + ".y", "1"));
        parse_search_wrapped(htmlPost(opac_url, nvpairs, true), 1);

        // Reset step 2: go back to first page
        nvpairs = s_pageform;
        name = getNameToolbarFirstPage(doc);
        nvpairs.add(new BasicNameValuePair(name + ".x", "1"));
        nvpairs.add(new BasicNameValuePair(name + ".y", "1"));
        parse_search_wrapped(htmlPost(opac_url, nvpairs, true), 1);
    }

    /**
     * Parsed Detail-Seite eines Suchergebnisses
     * @param id
     * @param doc
     * @return
     * @throws IOException
     * @throws OpacErrorException
     */
    DetailedItem parseResult(String id, Document doc)
            throws IOException, OpacErrorException {
        List<NameValuePair> nvpairs;
        DetailedItem res = new DetailedItem();

        if (doc.select("#R001 img").size() == 1) {
            String cover_url = doc.select("#R001 img").first().absUrl("src");
            if (!cover_url.endsWith("erne.gif")) {
                // If there is no cover, the first image usually is the "n Stars" rating badge
                res.setCover(cover_url);
            }
        }

        for (Element tr : doc.select("#R06 .aDISListe table tbody tr")) {
            if (tr.children().size() < 2) {
                continue;
            }
            String desc = tr.child(0).text().trim();
            String value = tr.child(1).text().trim();
            if (desc.equals("Medienart")) {
                if ( value.startsWith("[") && value.endsWith("]") ) {
                    value = value.substring(1, value.length()-1);
                }
            }
            if (value.contains("hier klicken") || value.startsWith("zur ") ||
                    desc.contains("URL")) {
                res.addDetail(new Detail(desc, tr.child(1).select("a").first().absUrl("href")));
            } else if("Kopierlink".equals(value)) {
                // nicht in Detail übernehmen, unnützt
            } else if("Zitierlink".equals(value)) {
                // nicht in Detail übernehmen, unnützt
            } else {
                res.addDetail(new Detail(desc, value));
            }

            if (desc.contains("Titel") && res.getTitle() == null) {
                // Hier fast gleich wie in Konto/Ausleihen (nur ohne Präfix wie z.B. [DVD-Video]
                res.setTitle(value.split("[:/;]")[0].trim());

                if( (res.getMediaType() == MediaType.DVD) && (res.getAuthor() == null)) {
                    String regie = stripRegie(value);
                    if (regie != null) {
                        res.setAuthor(regie);
                    }
                }
            }
            if (desc.contains("Medienart") && res.getMediaType() == null) {
                MediaType mediaType = checkType(value, true);
                if (mediaType != null) {
                    try {
                        res.setMediaType(mediaType);
                    } catch(IllegalArgumentException e) {
                        LOGGER.log(Level.WARNING, e.getMessage());
                    }
                }
            }

            if (desc.contains("Verfasser") && res.getAuthor() == null) {
                res.setAuthor(stripAuthor(value));
            }
        }

        if (res.getTitle() == null) {
            for (Detail d : res.getDetails()) {
                if (d.getDesc().contains("Gesamtwerk")
                        || d.getDesc().contains("Zeitschrift")) {
                    res.setTitle(d.getContent());
                    break;
                }
            }
        }

        if (doc.select(
                "input[value*=Reservieren], input[value*=Vormerken], " +
                        "input[value*=Einzelbestellung]")
               .size() > 0 && id != null) {
            res.setReservable(true);
            res.setReservation_info(id);
        }

        DateTimeFormatter fmt = DateTimeFormat.forPattern("dd.MM.yyyy").withLocale(Locale.GERMAN);
        if (doc.select("#R08 table.rTable_table, #R09 table.rTable_table").size() > 0) {
            Element table = doc.select("#R08 table.rTable_table, #R09 table.rTable_table").first();
            Map<Integer, String> colmap = new HashMap<>();
            int i = 0;
            for (Element th : table.select("thead tr th")) {
                String head = th.text().trim();
                if (head.contains("Bibliothek") || head.contains("Library")) {
                    colmap.put(i, "branch");
                } else if (head.contains("Standort") || head.contains("Location")) {
                    colmap.put(i, "location");
                } else if (head.contains("Signatur") || head.contains("Call number")) {
                    colmap.put(i, "signature");
                } else if (head.contains("URL")) {
                    colmap.put(i, "url");
                } else if (head.contains("Status") || head.contains("Hinweis")
                        || head.contains("Leihfrist") || head.matches(".*Verf.+gbarkeit.*")) {
                    colmap.put(i, "status");
                }
                i++;
            }

            for (Element tr : table.select("tbody tr")) {
                Copy copy = new Copy();
                for (Entry<Integer, String> entry : colmap.entrySet()) {
                    if (entry.getValue().equals("status")) {
                        String status = tr.child(entry.getKey()).text().trim();
                        String currentStatus =
                                copy.getStatus() != null ? copy.getStatus() + " - " : "";
                        if (status.contains(" am: ")) {
                            copy.setStatus(currentStatus + status.split("-")[0]);
                            try {
                                copy.setReturnDate(fmt.parseLocalDate(status.split(": ")[1]));
                            } catch (IllegalArgumentException e) {
                                e.printStackTrace();
                            }
                        } else {
                            copy.setStatus(currentStatus + status);
                        }
                    } else {
                        copy.set(entry.getValue(), tr.child(entry.getKey()).text().trim());
                    }
                }
                res.addCopy(copy);
            }
        }

        if (doc.select("a:contains(Kopierlink)").size() > 0) {
            res.setId(doc.select("a:contains(Kopierlink)").attr("href"));
        } else if (doc.select("a:contains(Zitierlink)").size() > 0) {
            res.setId(doc.select("a:contains(Zitierlink)").attr("href"));
        } else {
            res.setId(""); // null would be overridden by the UI, because there _is_
            // an id,< we just can not use it.
        }
        return res;
    }

    private String stripAuthor(String value) {
        Pattern pattern = Pattern
                // falls Jahreszahlen am Ende stehen müssten, z. B.
                // Clark, Christopher M., 1960-
//              .compile("(.*)[0-9]{4,4}-([0-9]{4,4})*\\s*$");
                // nach Jahreszahlen interessiert nicht., z.B.
                // Händel, Georg Friedrich, 1685-1759 [Komponist/in]
                .compile("(.*)[0-9]{4,4}-([0-9]{4,4}){0,1}.*");

        Matcher nameMatcher = pattern.matcher(value);
        if (nameMatcher.find()) {
            String name = nameMatcher.group(1).trim();
            if (name.endsWith(",")) {
                return name.substring(0, name.length()-1);
            }
            return name;
        }
        return value;
    }

    private static String stripRegie(String value) {
        Pattern pattern = Pattern.compile("Regie:[^.]*");
        Matcher matcher = pattern.matcher(value);
        if (matcher.find()) {
            return matcher.group(0).trim();
        }
        return value;
    }

    @Override
    public DetailedItem getResult(int position) throws IOException,
            OpacErrorException {
        if (s_reusedoc != null) {
            return getResultById(null, null);
        }
        throw new UnsupportedOperationException();
    }

    private String reservation_selection = null;

    @Override
    public ReservationResult reservation(DetailedItem item, Account account,
            int useraction, String selection) throws IOException {

        Document doc;
        List<NameValuePair> nvpairs;
        ReservationResult res = null;

        if (selection != null && selection.equals("")) {
            selection = null;
        }

        if (!"confirmed".equals(selection)) {
            reservation_selection = selection;
        }

        if (s_pageform == null) {
            return new ReservationResult(Status.ERROR);
        }

        // Load details
        nvpairs = s_pageform;
        int i = 0;
        List<Integer> indexes = new ArrayList<>();
        for (NameValuePair np : nvpairs) {
            if (np.getName().contains("$Toolbar_")
                    || np.getName().contains("selected")) {
                indexes.add(i);
            }
            i++;
        }
        for (int j = indexes.size() - 1; j >= 0; j--) {
            nvpairs.remove((int) indexes.get(j));
        }
        nvpairs.add(new BasicNameValuePair("selected", "ZTEXT       "
                + item.getReservation_info()));
        htmlPost(opac_url, nvpairs, true);
        // Yep, two times -Immernoch?
        doc = htmlPost(opac_url, nvpairs, true);

        List<NameValuePair> form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && (!"submit".equals(input.attr("type"))
                    || input.val().contains("Reservieren")
                    || input.val().contains("Einzelbestellung")
                    || input.val().contains("Vormerken"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        doc = htmlPost(opac_url, form, true);
        if (doc.select(".message h1, .msgpage h1").size() > 0) {
            String msg = doc.select(".message h1, .msgpage h1").text().trim();
            res = new ReservationResult(MultiStepResult.Status.ERROR, msg);
            form = new ArrayList<>();
            for (Element input : doc.select("input")) {
                if (!"image".equals(input.attr("type"))
                        && !"checkbox".equals(input.attr("type"))
                        && !"".equals(input.attr("name"))) {
                    form.add(new BasicNameValuePair(input.attr("name"), input
                            .attr("value")));
                }
            }
            doc = htmlPost(opac_url, form, true);
        } else {
            try {
                doc = handleLoginForm(doc, account);
            } catch (OpacErrorException e1) {
                return new ReservationResult(MultiStepResult.Status.ERROR,
                        e1.getMessage());
            }

            if (useraction == 0 && selection == null && doc.select("#F23 .klein").size() > 0) {
                // fee warning (old versions)
                // in new versions, #F23 is a selection if you want a notification when the
                // reservation is ready.
                res = new ReservationResult(
                        MultiStepResult.Status.CONFIRMATION_NEEDED);
                List<String[]> details = new ArrayList<>();
                details.add(new String[]{doc.select("#F23").text()});
                res.setDetails(details);
            } else if (doc.select("#AUSGAB_1").size() > 0 && reservation_selection == null) {
                List<Map<String, String>> sel = new ArrayList<>();
                for (Element opt : doc.select("#AUSGAB_1 option")) {
                    if (opt.text().trim().length() > 0) {
                        Map<String, String> selopt = new HashMap<>();
                        selopt.put("key", opt.val());
                        selopt.put("value", opt.text());
                        sel.add(selopt);
                    }
                }
                res = new ReservationResult(
                        MultiStepResult.Status.SELECTION_NEEDED, doc.select(
                        "#AUSGAB_1").first().parent().select("span").text());
                res.setSelection(sel);
            } else if (doc.select("#FSET01 select[name=select$0]").size() > 0 &&
                    (reservation_selection == null || !reservation_selection.contains("_SEP_"))) {
                // Munich: "Benachrichtigung mit E-Mail"
                List<Map<String, String>> sel = new ArrayList<>();
                for (Element opt : doc.select("select[name=select$0] option")) {
                    if (opt.text().trim().length() > 0) {
                        Map<String, String> selopt = new HashMap<>();
                        selopt.put("value", opt.text());
                        if (reservation_selection != null) {
                            selopt.put("key", opt.val() + "_SEP_" + reservation_selection);
                        } else {
                            selopt.put("key", opt.val());
                        }
                        sel.add(selopt);
                    }
                }
                res = new ReservationResult(
                        MultiStepResult.Status.SELECTION_NEEDED, doc.select(
                        "#FSET01 select[name=select$0]").first().parent().select("span").text());
                res.setSelection(sel);
            } else if (reservation_selection != null || doc.select("#AUSGAB_1").size() == 0) {
                if (doc.select("#AUSGAB_1").size() > 0 && reservation_selection != null) {
                    if (reservation_selection.contains("_SEP_")) {
                        doc.select("#AUSGAB_1")
                           .attr("value", reservation_selection.split("_SEP_")[1]);
                    } else {
                        doc.select("#AUSGAB_1").attr("value", reservation_selection);
                    }
                }
                if (doc.select("#FSET01 select[name=select$0]").size() > 0 &&
                        reservation_selection != null) {
                    if (reservation_selection.contains("_SEP_")) {
                        doc.select("#FSET01 select[name=select$0]")
                           .attr("value", reservation_selection.split("_SEP_")[0]);
                    } else {
                        doc.select("#FSET01 select[name=select$0]")
                           .attr("value", reservation_selection);
                    }
                }
                if (doc.select("#BENJN_1").size() > 0) {
                    if (data.optBoolean("reservation_notification_enabled")) {
                        doc.select("#BENJN_1").attr("value", "Ja");
                    } else {
                        // Notification not requested because some libraries notify by snail mail
                        // and take a fee for it (Example: Stuttgart_Uni)
                        doc.select("#BENJN_1").attr("value", "Nein");
                    }
                }
                if (doc.select(".message h1, .msgpage h1").size() > 0) {
                    String msg = doc.select(".message h1, .msgpage h1").text().trim();
                    form = new ArrayList<>();
                    for (Element input : doc.select("input")) {
                        if (!"image".equals(input.attr("type"))
                                && !"checkbox".equals(input.attr("type"))
                                && !"".equals(input.attr("name"))) {
                            form.add(new BasicNameValuePair(input.attr("name"),
                                    input.attr("value")));
                        }
                    }
                    doc = htmlPost(opac_url, form, true);
                    if (!msg.contains("Reservation ist erfolgt")) {
                        res = new ReservationResult(
                                MultiStepResult.Status.ERROR, msg);
                    } else {
                        res = new ReservationResult(MultiStepResult.Status.OK,
                                msg);
                    }
                } else {
                    form = new ArrayList<>();
                    for (Element input : doc.select("input, select")) {
                        if (!"image".equals(input.attr("type"))
                                && !"submit".equals(input.attr("type"))
                                && !"checkbox".equals(input.attr("type"))
                                && !"".equals(input.attr("name"))) {
                            form.add(new BasicNameValuePair(input.attr("name"),
                                    input.attr("value")));
                        }
                    }
                    form.add(new BasicNameValuePair("textButton",
                            "Reservation abschicken"));
                    res = new ReservationResult(MultiStepResult.Status.OK);
                    doc = htmlPost(opac_url, form, true);

                    String buttonText = doc.select("input[name=textButton]")
                            .attr("value");
                    if (buttonText.contains("kostenpflichtig bestellen")
                            || buttonText.contains("Bestellung / Vormerkung abschicken")) {
                        // Munich, new version in Zürich
                        if (doc.select(".achtung").size() > 0 && !"confirmed".equals(selection)) {
                            // fee warning (new version in Zürich 2019/06)
                            res = new ReservationResult(
                                    MultiStepResult.Status.CONFIRMATION_NEEDED);
                            List<String[]> details = new ArrayList<>();
                            details.add(new String[]{doc.select(".achtung").text()});
                            res.setDetails(details);
                        } else {
                            form = new ArrayList<>();
                            for (Element input : doc.select("input, select")) {
                                if (!"image".equals(input.attr("type"))
                                        && !"submit".equals(input.attr("type"))
                                        && !"checkbox".equals(input.attr("type"))
                                        && !"".equals(input.attr("name"))) {
                                    form.add(new BasicNameValuePair(input.attr("name"),
                                            input.attr("value")));
                                }
                            }
                            form.add(new BasicNameValuePair("textButton",
                                    doc.select("input[name=textButton]").first().attr("value")));
                            doc = htmlPost(opac_url, form, true);
                        }
                    }

                    String msgTest = "";
                    if (doc.select(".message h1, .msgpage h1").size() > 0) {
                        msgTest = doc.select(".message h1, .msgpage h1").text().trim();
                    } else if (doc.select(".hinweis").size() > 0) {
                        msgTest = doc.select(".hinweis").text().trim();
                    }

                    if ( ! msgTest.isEmpty() ) {
                        String msg = msgTest;
                        form = new ArrayList<>();
                        for (Element input : doc.select("input")) {
                            if (!"image".equals(input.attr("type"))
                                    && !"checkbox".equals(input.attr("type"))
                                    && !"".equals(input.attr("name"))) {
                                form.add(new BasicNameValuePair(input
                                        .attr("name"), input.attr("value")));
                            }
                        }
                        doc = htmlPost(opac_url, form, true);
                        // Reservation || Der Bestellwunsch (Munich)
                        if (!msg.contains(" ist erfolgt")) {
                            res = new ReservationResult(
                                    MultiStepResult.Status.ERROR, msg);
                        } else {
                            res = new ReservationResult(
                                    MultiStepResult.Status.OK, msg);
                        }
                    } else if (doc.select("#R01").text()
                                  .contains("Informationen zu Ihrer Reservation")) {
                        String msg = doc.select("#OPACLI").text().trim();
                        form = new ArrayList<>();
                        for (Element input : doc.select("input")) {
                            if (!"image".equals(input.attr("type"))
                                    && !"checkbox".equals(input.attr("type"))
                                    && !"".equals(input.attr("name"))) {
                                form.add(new BasicNameValuePair(input
                                        .attr("name"), input.attr("value")));
                            }
                        }
                        doc = htmlPost(opac_url, form, true);
                        if (!msg.contains("Reservation ist erfolgt")) {
                            res = new ReservationResult(
                                    MultiStepResult.Status.ERROR, msg);
                        } else {
                            res = new ReservationResult(
                                    MultiStepResult.Status.OK, msg);
                        }
                    } else if (doc.select(".alert").size() > 0) {
                        // Zuerich: message "available media can not be reserved"
                        String msg = doc.select(".alert").first().ownText();
                        if (msg.contains("nicht reserviert werden")) {
                            res = new ReservationResult(MultiStepResult.Status.ERROR, msg);
                            doc = reservationGoBack(doc);
                        }
                    }
                }
            }
        }

        if (res == null
                || res.getStatus() == MultiStepResult.Status.SELECTION_NEEDED
                || res.getStatus() == MultiStepResult.Status.CONFIRMATION_NEEDED) {
            doc = reservationGoBack(doc);
        }

        // Reset
        try {
            reset(doc);
        } catch (OpacErrorException e) {
            e.printStackTrace();
        }

        return res;
    }

    private Document reservationGoBack(Document doc) throws IOException {
        // cancels the reservation process, i.e. goes back to the result detail page.
        int max_steps = 3;
        while (max_steps > 0) {
            // In newer OPACs, e.g. Zürich, we need to step back multiple times
            List<NameValuePair> form;
            form = new ArrayList<>();
            for (Element input : doc.select("input, select")) {
                if (!"image".equals(input.attr("type"))
                        && !"submit".equals(input.attr("type"))
                        && !"checkbox".equals(input.attr("type"))
                        && !"".equals(input.attr("name"))) {
                    form.add(new BasicNameValuePair(input.attr("name"), input
                            .attr("value")));
                }
            }
            Element button = doc.select("input[value=Abbrechen], input[value=Zurück]").first();
            if (button == null) {
                return doc;
            }
            form.add(new BasicNameValuePair(button.attr("name"), button.attr("value")));
            doc = htmlPost(opac_url, form, true);
        }

        // Reset
        try {
            reset(doc);
        } catch (OpacErrorException e) {
            e.printStackTrace();
        }

        return doc;
    }

    void updatePageform(Document doc) {
        s_pageform = extractForm(doc);
        /*
        s_pageform = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                if (input.attr("value").equals("")) continue;
                s_pageform.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
         */
    }

    private ArrayList<NameValuePair> extractForm(Document doc) {
        ArrayList<NameValuePair> form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                if (input.attr("value").equals("")) continue;
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        return form;
    }


    @Override
    public ProlongResult prolong(String media, Account account, int useraction,
            String selection) throws IOException {
        Document doc;

        try {
            _start();
        } catch (OpacErrorException e) {
            return new ProlongResult(Status.ERROR, e.getMessage());
        }
        try {
            doc = login(account);
        } catch (OpacErrorException e) {
            return new ProlongResult(Status.ERROR, e.getMessage());
        }
        Ausleihen ausleihen = getAusleihen(doc);

        if (ausleihen.alink == null) {
            return new ProlongResult(Status.ERROR);
        }

        doc = htmlGet(ausleihen.alink);

        List<NameValuePair> form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        for (Element tr : getServiceElements(doc)) {
            if (tr.select("input").attr("name").equals(media.split("\\|")[0])) {
                boolean disabled = tr.select("input").hasAttr("disabled");
                try {
                    disabled = (
                            disabled
                                    || tr.child(4).text().matches(".*nicht verl.+ngerbar.*")
                                    || tr.child(4).text().matches(".*Verl.+ngerung nicht m.+glich.*")
                    );
                } catch (Exception e) {
                }

                if (disabled) {
                    form.add(new BasicNameValuePair("$Toolbar_0.x", "1"));
                    form.add(new BasicNameValuePair("$Toolbar_0.y", "1"));
                    htmlPost(opac_url, form, true);
                    return new ProlongResult(Status.ERROR, tr.child(4).text().trim());
                }
            }
        }
        form.add(new BasicNameValuePair(media.split("\\|")[0], "on"));
        // Stuttgart: textButton$0, others: textButton$1
        String buttonName = doc.select("input[value=Markierte Titel verlängern]").attr("name");
        form.add(new BasicNameValuePair(!"".equals(buttonName) ? buttonName : "textButton$1",
                "Markierte Titel verlängern"));
        doc = htmlPost(opac_url, form, true);

        form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        form.add(new BasicNameValuePair("$Toolbar_0.x", "1"));
        form.add(new BasicNameValuePair("$Toolbar_0.y", "1"));
        htmlPost(opac_url, form, true);

        return new ProlongResult(Status.OK);
    }

    @Override
    public ProlongAllResult prolongAll(Account account, int useraction,
            String selection) throws IOException {
        Document doc;
        try {
            _start();
        } catch (OpacErrorException e) {
            return new ProlongAllResult(Status.ERROR, e.getMessage());
        }
        try {
            doc = login(account);
        } catch (OpacErrorException e) {
            return new ProlongAllResult(Status.ERROR, e.getMessage());
        }
        Ausleihen ausleihen = getAusleihen(doc);
        if (ausleihen.alink == null) {
            return new ProlongAllResult(Status.ERROR);
        }

        doc = htmlGet(ausleihen.alink);

        List<NameValuePair> form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
            if ("checkbox".equals(input.attr("type"))
                    && !input.hasAttr("disabled")) {
                form.add(new BasicNameValuePair(input.attr("name"), "on"));
            }
        }
        // Stuttgart: textButton$0, others: textButton$1
        String buttonName = doc.select("input[value=Markierte Titel verlängern]").attr("name");
        form.add(new BasicNameValuePair(!"".equals(buttonName) ? buttonName : "textButton$1",
                "Markierte Titel verlängern"));
        doc = htmlPost(opac_url, form, true);

        List<Map<String, String>> result = new ArrayList<>();
        for (Element tr : doc.select(".rTable_div tbody tr")) {
            Map<String, String> line = new HashMap<>();
            line.put(ProlongAllResult.KEY_LINE_TITLE,
                    tr.child(3).text().split("[:/;]")[0].trim());
            line.put(ProlongAllResult.KEY_LINE_NEW_RETURNDATE, tr.child(1)
                                                                 .text());
            line.put(ProlongAllResult.KEY_LINE_MESSAGE, tr.child(4).text());
            result.add(line);
        }

        form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        form.add(new BasicNameValuePair("$Toolbar_0.x", "1"));
        form.add(new BasicNameValuePair("$Toolbar_0.y", "1"));
        htmlPost(opac_url, form, true);

        return new ProlongAllResult(Status.OK, result);
    }

    @Override
    public ProlongAllResult prolongMultiple(List<String> media,
            Account account, int useraction, String selection) throws IOException {
        return null;
    }

    @Override
    public CancelResult cancel(String media, Account account, int useraction,
            String selection) throws IOException, OpacErrorException {
        String rlink = null;
        Document doc;
        rlink = media.split("\\|")[1].replace("requestCount=", "fooo=");
        _start();
        try {
            doc = login(account);
        } catch (OpacErrorException e) {
            return new CancelResult(Status.ERROR, e.getMessage());
        }
        for (Element tr : getServiceElements(doc)) {
            String url = media.split("\\|")[1].toUpperCase(Locale.GERMAN);
            String sp = "SZM";
            if (url.contains("SP=")) {
                Map<String, String> qp = getQueryParamsFirst(url);
                if (qp.containsKey("SP")) {
                    sp = qp.get("SP");
                }
            }
            if (tr.select("a").size() == 1) {
                if ((tr.text().contains("Reservationen") || tr.text().contains("Vormerkung") ||
                        tr.text().contains("Bestellung"))
                        && !tr.child(0).text().trim().equals("")
                        && tr.select("a").first().attr("href")
                             .toUpperCase(Locale.GERMAN)
                             .contains("SP=" + sp)) {
                    rlink = tr.select("a").first().absUrl("href");
                }
            }
        }
        if (rlink == null) {
            return new CancelResult(Status.ERROR);
        }

        doc = htmlGet(rlink);

        List<NameValuePair> form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        form.add(new BasicNameValuePair(media.split("\\|")[0], "on"));
        // Stuttgart: textButton, others: textButton$0
        String buttonName = doc.select("input[value=Markierte Titel löschen]").attr("name");
        form.add(new BasicNameValuePair(!"".equals(buttonName) ? buttonName : "textButton$0",
                "Markierte Titel löschen"));
        doc = htmlPost(opac_url, form, true);

        form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        form.add(new BasicNameValuePair("$Toolbar_0.x", "1"));
        form.add(new BasicNameValuePair("$Toolbar_0.y", "1"));
        htmlPost(opac_url, form, true);

        return new CancelResult(Status.OK);
    }

    private Document login(Account account) throws IOException, OpacErrorException {
        Document doc;
        if (accountFormOldstyle) {
            doc = htmlGet(opac_url + ";jsessionid=" + s_sid + "?service="
                    + s_service + getSpParams("SBK"));
        } else {
            logInfo("%s - url %s, jessionid %s", "login", opac_url, s_sid);
            //c = htmlPost("https://stadtbibliothek-stuttgart.de/aDISWeb/_" + s_sid + "/app", accountFormBody, false);
            doc = htmlPost(opac_url, accountFormBody, false);
        }
        doc = handleLoginForm(doc, account);
        return doc;
    }

    @Override
    public AccountData account(Account account) throws IOException,
            JSONException, OpacErrorException {
        logInfo("account - start");
        _start();

        Document doc = login(account);

        boolean split_title_author = true;
        if (doc.head().html().contains("VOEBB")) {
            split_title_author = false;
        }

        AccountData adata = new AccountData(account.getId());
        for (Element tr : doc.select(".aDISListe tr")) {
            if (tr.child(0).text().matches(".*F.+llige Geb.+hren.*")) {
                logInfo("account - pendingFees: %s", tr.child(1).text().trim());
                adata.setPendingFees(tr.child(1).text().trim());
            }
            if (tr.child(0).text().matches(".*Ausweis g.+ltig bis.*")) {
                logInfo("account - validUntil: %s", tr.child(1).text().trim());
                adata.setValidUntil(tr.child(1).text().trim());
            }
        }
        DateTimeFormatter fmt = DateTimeFormat.forPattern("dd.MM.yyyy").withLocale(Locale.GERMAN);

        // Versuch Ausleihen per POST anzuklicken
        List<NameValuePair> form = extractForm(doc);
        form.add(new BasicNameValuePair("selected", "ZTEXT       *SZA"));
        Document adoc = htmlPost(opac_url, form, false);

        // Ausleihen
        logInfo("account - getAusleihen(doc)");
        List<LentItem> lent = new ArrayList<>();
        // Ausleihen ausleihen = null;
//        Ausleihen ausleihen = getAusleihen(doc);

//        if (ausleihen.alink != null) {
//            Document adoc = htmlGet(ausleihen.alink);
//            s_alink = ausleihen.alink;
//            List<NameValuePair> form = new ArrayList<>();
            form = new ArrayList<>();
            String prolongTest = null;
            for (Element input : adoc.select("input, select")) {
                if (!"image".equals(input.attr("type"))
                        && !"submit".equals(input.attr("type"))
                        && !"".equals(input.attr("name"))) {
                    if (input.attr("type").equals("checkbox")
                            && !input.hasAttr("value")) {
                        input.val("on");
                    }
                    form.add(new BasicNameValuePair(input.attr("name"), input
                            .attr("value")));
                } else if (input.val().matches(".+verl.+ngerbar.+")) {
                    prolongTest = input.attr("name");
                }
            }
            if (prolongTest != null) {
                form.add(new BasicNameValuePair(prolongTest,
                        "Markierte Titel verlängerbar?"));
                Document adoc_new = htmlPost(opac_url, form, true);
                if (adoc_new.select(".message h1, .msgpage h1").size() == 0) {
                    adoc = adoc_new;
                }
            }
            parseMediaList(adoc, null, lent, split_title_author);
            // assert (lent.size() == ausleihen.anum);
            form = new ArrayList<>();
            boolean cancelButton = false;
            for (Element input : adoc.select("input, select")) {
                if (!"image".equals(input.attr("type"))
                        && !"submit".equals(input.attr("type"))
                        && !"checkbox".equals(input.attr("type"))
                        && !"".equals(input.attr("name"))) {
                    form.add(new BasicNameValuePair(input.attr("name"), input
                            .attr("value")));
                }
                if ("submit".equals(input.attr("type")) &&
                        ("Abbrechen".equals(input.attr("value")) || input.attr("value").contains("Zur Übersicht")) && !cancelButton) {
                    // Stuttgart: Cancel button instead of toolbar back button
                    form.add(new BasicNameValuePair(input.attr("name"), input.attr("value")));
                    cancelButton = true;
                }
            }
            if (!cancelButton) {
                form.add(new BasicNameValuePair("$Toolbar_0.x", "1"));
                form.add(new BasicNameValuePair("$Toolbar_0.y", "1"));
            }
            doc = htmlPost(opac_url, form, true);
//        } else {
//            assert (ausleihen.anum == 0);
//        }

        adata.setLent(lent);

        Reservierungen reservierungen = getReservierungen(doc);
        /*
        List<String[]> rlinks = new ArrayList<>();
        int rnum = 0;
        for (Element tr : getServiceElements(doc)) {
            if (tr.select("a").size() == 1) {
                if ((tr.text().contains("Reservationen")
                        || tr.text().contains("Vormerkung")
                        || tr.text().contains("Fernleihbestellung")
                        || tr.text().contains("Bereitstellung")
                        || tr.text().contains("Bestellw")
                        || tr.text().contains("Magazin"))
                        && !tr.child(0).text().trim().equals("")) {
                    rlinks.add(new String[]{
                            tr.select("a").text(),
                            tr.select("a").first().absUrl("href"),
                    });
                    rnum += Integer.parseInt(tr.child(0).text().replaceAll("[^\\d]", "").trim());
                }
            }
        }
        */

        List<ReservedItem> res = new ArrayList<>();
        for (String[] rlink : reservierungen.rlinks) {
            Document rdoc = htmlGet(rlink[1]);
            boolean error =
                    parseReservationList(rdoc, rlink, split_title_author, res, fmt, stringProvider);
            if (error) {
                // Maybe we should send a bug report here, but using ACRA breaks
                // the unit tests
                adata.setWarning("Beim Abrufen der Reservationen ist ein Problem aufgetreten");
            }

            form = new ArrayList<>();
            for (Element input : rdoc.select("input, select")) {
                if (!"image".equals(input.attr("type"))
                        && !"submit".equals(input.attr("type"))
                        && !"checkbox".equals(input.attr("type"))
                        && !"".equals(input.attr("name"))) {
                    form.add(new BasicNameValuePair(input.attr("name"), input
                            .attr("value")));
                }
            }

            // find back button
            if (rdoc.select("#Toolbar_0").size() > 0) {
                form.add(new BasicNameValuePair("$Toolbar_0.x", "1"));
                form.add(new BasicNameValuePair("$Toolbar_0.y", "1"));
            } else if (rdoc.select("input[value=Abbrechen], input[value*=Übersicht]").size() > 0) {
                Element button = rdoc.select("input[value=Abbrechen], input[value*=Übersicht]").first();
                form.add(new BasicNameValuePair(button.attr("name"), button.attr("value")));
            }
            htmlPost(opac_url, form, true);
        }

        assert (res.size() == reservierungen.rnum);

        adata.setReservations(res);

        return adata;
    }

    static Elements getServiceElements(Document doc) {
        return doc.select("#konto-services");
        /*
        Elements elements = doc.select("#konto-services");
        if (elements.size() == 1) {
            return elements.first();
        }
        return null;
         */
        // return doc.select(".rTable_div tr");
    }

    private class Ausleihen {
        int anum;
        String alink;

        Ausleihen(int anum, String alink) {
            this.anum = anum;
            this.alink = alink;
        }
    }

    Ausleihen getAusleihen(Document doc) {
        Elements serviceElements = getServiceElements(doc);
        if (serviceElements.size() == 1) {
            for (Element a : serviceElements.first().select("a")) {
                String alink = a.absUrl("href");
                if (alink.contains("sp=S*SZA")) {
                    int anum = Integer.parseInt(a.text().replaceAll("[^\\d]", "").trim());
                    return new Ausleihen(anum, alink);
                }
            }
        }
        return new Ausleihen(0, null);
    }

    private class Reservierungen {
        int rnum;
        List<String[]> rlinks;

        Reservierungen(int rnum, List<String[]> rlinks) {
            this.rnum = rnum;
            this.rlinks = rlinks;
        }
    }

    Reservierungen getReservierungen(Document doc) {
        List<String[]> rlinks = new ArrayList<>();
        int rnum = 0;

        List<ReservedItem> res = new ArrayList<>();
        Elements serviceElements = getServiceElements(doc);
        if (serviceElements.size() == 1) {
            for (Element a: serviceElements.first().select("a")) {
                String aText = a.text();
                if ((aText.contains("Reservationen")
                        || aText.contains("Vormerkung")
                        || aText.contains("Fernleihbestellung")
                        || aText.contains("Bereitstellung")
                        || aText.contains("Bestellw")
                        || aText.contains("Magazin"))
                        && !aText.trim().equals("")) {

                    rlinks.add(new String[]{
                            aText,
                            a.absUrl("href"),
                    });

                    rnum += Integer.parseInt(aText.replaceAll("[^\\d]", "").trim());
                }
            }
        }
        return new Reservierungen(rnum, rlinks);
    }

    static boolean parseReservationList(Document doc, String[] rlink, boolean split_title_author,
            List<ReservedItem> res, DateTimeFormatter fmt, StringProvider stringProvider) {
        boolean error = false;
        boolean interlib = doc.html().contains("Ihre Fernleih-Bestellung");
        boolean stacks = doc.html().contains("aus dem Magazin");
        boolean provision = doc.html().contains("Ihre Bereitstellung");
        Map<String, Integer> colmap = new HashMap<>();
        colmap.put("title", 2);
        colmap.put("branch", 1);
        colmap.put("expirationdate", 0);
        int i = 0;
        for (Element th : doc.select(".rTable_div thead tr th")) {
            if (th.text().contains("Bis")) {
                colmap.put("expirationdate", i);
            }
            if (th.text().contains("Ausgabeort")) {
                colmap.put("branch", i);
            }
            if (th.text().contains("Titel")) {
                colmap.put("title", i);
            }
            if (th.text().contains("Hinweis")) {
                colmap.put("status", i);
            }
            i++;

        }
        for (Element tr : doc.select(".rTable_div tbody tr")) {
            if (tr.children().size() >= colmap.size()) {
                ReservedItem item = new ReservedItem();
                String text = tr.child(colmap.get("title")).html();
                text = Jsoup.parse(text.replaceAll("(?i)<br[^>]*>", ";")).text();
                if (split_title_author) {
                    parseItemText(text, "[:/;\n]", split_title_author, item);
                } else {
                    item.setTitle(text);
                }

                String branch = tr.child(colmap.get("branch")).text().trim();
                if (interlib) {
                    branch = stringProvider
                            .getFormattedString(StringProvider.INTERLIB_BRANCH, branch);
                } else if (stacks) {
                    branch = stringProvider
                            .getFormattedString(StringProvider.STACKS_BRANCH, branch);
                } else if (provision) {
                    branch = stringProvider
                            .getFormattedString(StringProvider.PROVISION_BRANCH, branch);
                }
                item.setBranch(branch);

                if (colmap.containsKey("status")) {
                    String status = tr.child(colmap.get("status")).text().trim();
                    if (!"".equals(status)) item.setStatus(status);
                }

                if (rlink[0].contains("Abholbereit") || rlink[0].contains("Bereitstellung")) {
                    // Abholbereite Bestellungen
                    item.setStatus("bereit");
                    if (tr.child(0).text().trim().length() >= 10) {
                        item.setExpirationDate(fmt.parseLocalDate(
                                tr.child(colmap.get("expirationdate")).text().trim()
                                  .substring(0, 10)));
                    }
                } else {
                    // Nicht abholbereite
                    if (tr.select("input[type=checkbox]").size() > 0
                            && (rlink[1].toUpperCase(Locale.GERMAN).contains(
                            "SP=SZM") || rlink[1].toUpperCase(
                            Locale.GERMAN).contains("SP=SZW") || rlink[1].toUpperCase(
                            Locale.GERMAN).contains("SP=SZB"))) {
                        item.setCancelData(
                                tr.select("input[type=checkbox]").attr("name") + "|" +
                                        rlink[1]);
                    }
                }
                res.add(item);
            } else {
                // This is a strange bug where sometimes there is only three
                // columns
                error = true;
            }
        }
        return error;
    }

    static void parseMediaList(Document adoc, String alink, List<LentItem> lent,
            boolean split_title_author) {
        DateTimeFormatter fmt = DateTimeFormat.forPattern("dd.MM.yyyy").withLocale(Locale.GERMAN);
        for (Element tr : adoc.select(".rTable_div tbody tr")) {
            LentItem item = new LentItem();
            String text = Jsoup.parse(tr.child(3).html().replaceAll("(?i)<br[^>]*>", "#"))
                               .text();
            if (text.contains(" / ")) {
                // Format "Titel / Autor #Sig#Nr", z.B. normale Ausleihe in Berlin
                parseItemText(text, "[/#\n]", split_title_author, item);
            } else if (text.contains(":")) {
                // Format "Autor: Titel - Verlag - ISBN:... #Nummer", z.B. Fernleihe in Berlin
                String[] split = text.split("#");
                String[] aut_tit = split[0].split(": ");
                item.setAuthor(aut_tit[0].replaceFirst("([^:;\n]+)[:;\n](.*)$", "$1").trim());
                if (aut_tit.length > 1) {
                    item.setTitle(
                            aut_tit[1].replaceFirst("([^:;\n]+)[:;\n](.*)$", "$1").trim());
                }
                //Is always the last one...
                String id = split[split.length - 1];
                item.setId(id);
            } else {
                // Format "Titel #Sig#Nr", z.B. normale Ausleihe Stuttgart aber ohne Author
                parseItemText(text, "[/#\n]", split_title_author, item);
                // Author fehlt in diesem Fall
                item.setAuthor(null );
            }
            String date = tr.child(1).text().trim();
            if (date.contains("-")) {
                // Nürnberg: "29.03.2016 - 26.04.2016"
                // for beginning and end date in one field
                date = date.split("-")[1].trim();
            }
            try {
                item.setDeadline(fmt.parseLocalDate(date));
            } catch (IllegalArgumentException e) {
                e.printStackTrace();
            }
            item.setHomeBranch(tr.child(2).text().trim());
            if (tr.select("input[type=checkbox]").hasAttr("disabled")) {
                item.setRenewable(false);
            } else {
                try {
                    item.setRenewable(
                            !tr.child(4).text().matches(".*nicht verl.+ngerbar.*")
                            && !tr.child(4).text().matches(".*Verl.+ngerung nicht m.+glich.*")
                    );
                } catch (Exception e) {

                }
                Elements checkbox = tr.select("input[type=checkbox]");
                String checkboxName = checkbox.attr("name");
                item.setProlongData(checkboxName);
                        // tr.select("input[type=checkbox]").attr("name") + "|" + alink);
            }

            lent.add(item);
        }
    }

    /**
     * Sets Title, Autor and MediaType in AccountItem
     *
     * @param text               Textzeile mit Titel, Author etc und Id
     * @param seps               separetors
     * @param split_title_author switch whether to split title and author
     * @param item               Reserved- or LentItem in dem Title und Mediatype abgelegt werden
     *                           sollen
     */
    static void parseItemText(String text, String seps, boolean split_title_author, AccountItem item) {
        final char HAKEN = (char) 172;
        final char SPACE = (char) 32; // " ".charAt(0);

        final String[] split = text.split(seps);

        MediaType mediaType = checkType(split[0], true);
        int indexTitle = 0;
        if ((mediaType!=null) && (mediaType != MediaType.UNKNOWN)) {
            indexTitle = 1;
        }
        String title = split[indexTitle];

        if (split_title_author) {
            title = title.replaceFirst("([^:;\n]+)[:;\n](.*)$", "$1");
        }

        // merkwürdiger Haken zwischen Wörtern in StB-Stuttgart durch Space ersetzen
        // mehrfache Leerzeichen durch ein Space ersetzen
        // Space am Anfang und Ende entfernen
        // title = title.replace(HAKEN, SPACE);
        char[] t2ca = new char[title.length()];
        boolean lastCharWasSpace = true;
        int j = 0;
        for (int i = 0; i < title.length(); i++) {
            char nextChar = title.charAt(i);
            if (nextChar == HAKEN) {
                nextChar = SPACE;
            }
            if (lastCharWasSpace && (nextChar == SPACE)) {
            } else {
                t2ca[j] = nextChar;
                j++;
                lastCharWasSpace = (nextChar == SPACE);
            }
        }
        if (lastCharWasSpace) {
            j--;
        }
        title = new String(t2ca, 0, j);

        // Leading/Trailing Spaces entfernen
        // title = title.trim();
        setTitleAndType(item, mediaType, title);

        // Author
        int indexAutor = indexTitle+1;
        if (indexAutor < split.length) {
            String author = split[indexAutor];
            if (mediaType == MediaType.DVD) {
                author =  stripRegie(split[indexAutor]);
            } else {
                author = author.replaceFirst("([^:;\n]+)[:;\n](.*)$", "$1").trim();
            }
            item.setAuthor(author);
        }

        // id is always the last one...
        String id = split[split.length - 1];
        item.setId(id);
    }

    /**
     *
     * @param text
     * @param only true: text soll nur aus Mediatype(key) und [] bestehen
     *             false: text soll mit [Mediatype(key)] beginnen
     * @return
     */
    private static MediaType checkType(String text, boolean only) {
        if (text.startsWith("[")) {
            int ei = text.indexOf("]");
            if ( (ei > 0) && (!only || (ei+1 == text.length()))) {
                String type = text.substring(1, ei);
                if (types.containsKey(type)) {
                    // [...] mit bekannten key
                    return types.get(type);
                } else {
                    // [...] aber ... unbekannt
                    return MediaType.UNKNOWN;
                }
            }
        }
        // kein [...]
        return null;
    }

    private static void setTitleAndType(AccountItem item, MediaType mediaType, String title) {
        final char SPACE = (char) 32; // " ".charAt(0);

        // Prefix MediaType "[...] ..." entfernen, z.B. "[DVD-Video] ..." am Anfang
        if (mediaType == null) {
            checkType(title, false);
        }
        if (mediaType == null) {
            // Default MediaType is BOOK
            item.setMediaType(MediaType.BOOK);
        } else {
            item.setMediaType(mediaType);
        }

        // Postfix MediaType "... [...]" entfernen, z. B. "... [CD]" am Ende
        if (title.endsWith("]")) {
            int ei = title.lastIndexOf("[");
            if (ei > 0) {
                String type = title.substring(ei + 1, title.length() - 1);
                if (types.containsKey(type)) {
                    item.setMediaType(types.get(type));
                    do {
                        ei--;
                    } while (title.charAt(ei) == SPACE);
                    title = title.substring(0, ei + 1);
                } else {
                    if (item.getMediaType() == null) {
                        item.setMediaType(MediaType.UNKNOWN);
                    }
                }
                // title = title.trim();
            }
        }
        if (item.getMediaType() == null) {
            // default
            item.setMediaType(MediaType.BOOK);
        }

        item.setTitle(title);
    }

    protected Document handleLoginForm(Document doc, Account account)
            throws IOException, OpacErrorException {

        if (doc.select("#LPASSW_1").size() == 0) {
            return doc;
        }

        doc.select("#LPASSW_1").val(account.getPassword());

        List<NameValuePair> form = new ArrayList<>();
        for (Element input : doc.select("input, select")) {
            if (!"image".equals(input.attr("type"))
                    && !"checkbox".equals(input.attr("type"))
                    && !"submit".equals(input.attr("type"))
                    && !"".equals(input.attr("name"))) {
                if (input.attr("id").equals("L#AUSW_1")
                        || input.attr("fld").equals("L#AUSW_1")
                        || input.attr("id").equals("IDENT_1")
                        || input.attr("id").equals("LMATNR_1")) {
                    input.attr("value", account.getName());
                }
                form.add(new BasicNameValuePair(input.attr("name"), input
                        .attr("value")));
            }
        }
        Element inputSend = doc.select("input[type=submit][value=Anmelden], input[type=submit][value=Anmeldung abschicken]").first();
        if (inputSend == null) {
            inputSend = doc.select("input[type=submit]").first();
        }
        form.add(new BasicNameValuePair(inputSend.attr("name"), inputSend
                .attr("value")));

        doc = htmlPost(opac_url, form, true);

        if (doc.select(".message h1, .alert, .msgpage h1").size() > 0) {
            String msg = doc.select(".message h1, .alert, .msgpage h1").text().trim();
            form = new ArrayList<>();
            for (Element input : doc.select("input")) {
                if (!"image".equals(input.attr("type"))
                        && !"checkbox".equals(input.attr("type"))
                        && !"".equals(input.attr("name"))) {
                    form.add(new BasicNameValuePair(input.attr("name"), input
                            .attr("value")));
                }
            }
            doc = htmlPost(opac_url, form, true);
            if (!msg.contains("Sie sind angemeldet") && !msg.contains("jetzt angemeldet")) {
                throw new OpacErrorException(msg);
            }
            return doc;
        } else if (doc.select("input.errstate").size() > 0) {
            // password field highlighted in red -> wrong password
            throw new OpacErrorException(stringProvider.getString(StringProvider.WRONG_LOGIN_DATA));
        } else {
            return doc;
        }
    }

    @Override
    public List<SearchField> parseSearchFields() throws IOException,
            JSONException, OpacErrorException {
        _start();

        Document doc = getAdvancedSearchDoc();

        List<SearchField> fields = new ArrayList<>();

        // Save data so that the search() function knows that this
        // is not a selectable search field
        JSONObject selectableData = new JSONObject();
        selectableData.put("selectable", false);

        // free search field (exists e.g. in HfM Karlsruhe)
        Element freeSearchField = doc.select("input[data-fld=THEMA2_1], input[fld=THEMA2_1], #Autosuggest").first();
        if (freeSearchField != null) {
            TextSearchField field = new TextSearchField();
            field.setId(freeSearchField.id());
            field.setFreeSearch(true);
            field.setDisplayName(freeSearchField.parent().select("label").text());
            field.setHint("");
            field.setData(selectableData);
            fields.add(field);
        }

        // dropdown to select which field you want to search in
        Elements searchoptions = doc.select("#SUCH01_1 option");
        if (searchoptions.size() == 0 && doc.select("input[data-fld=FELD01_1], input[fld=FELD01_1]").size() > 0) {
            // Hack is needed in Nuernberg
            searchoptions = doc.select("input[fld=FELD01_1]").first().previousElementSibling()
                               .select("option");
        }

        Set<String> fieldIds = new HashSet<>();
        for (Element opt : searchoptions) {
            // Damit doppelte Optionen nicht mehrfach auftauchen
            // (bei Stadtbücherei Stuttgart der Fall)
            if (fieldIds.contains(opt.attr("value"))) continue;

            TextSearchField field = new TextSearchField();
            field.setId(opt.attr("value"));
            field.setDisplayName(opt.text());
            field.setHint("");
            fields.add(field);

            fieldIds.add(field.getId());
        }

        for (Element row : doc.select("div[id~=F\\d+], .search-adv-source, .field-library")) {
            if (row.select("input[type=text]").size() == 1
                    && row.select("input, select").first().tagName()
                          .equals("input")) {
                // A single text search field
                Element input = row.select("input[type=text]").first();
                TextSearchField field = new TextSearchField();
                field.setId(input.attr("id"));
                field.setDisplayName(row.select("label").first().text());
                field.setHint("");
                field.setData(selectableData);
                fields.add(field);
            } else if (row.select("select").size() >= 1
                    && row.select("input[type=text]").size() == 0) {
                // Things like language, media type, etc.
                for (Element select : row.select("select")) {
                    DropdownSearchField field = new DropdownSearchField();
                    field.setId(select.id());
                    Element label = row.select("label[for=" + select.id() + "]").first();
                    if (label == null && row.select("select").size() == 1) {
                        label = row.select("label").first();
                    }
                    if (label != null) {
                        field.setDisplayName(label.text());
                        if (field.getDisplayName().matches("Verf.+gbarkeit")) {
                            field.setMeaning(SearchField.Meaning.AVAILABLE);
                        }
                    }
                    for (Element opt : select.select("option")) {
                        if (!"Bitte auswählen".equals(opt.val())) {
                            field.addDropdownValue(opt.attr("value"), opt.text());
                        }
                    }
                    if (field.getDisplayName().equals("oder Bezirk") ||
                            field.getDisplayName().equals("oder Bibliothek")) {
                        // VOeBB: Suche im Verbund oder Bezirk oder Bibliothek
                        if (doc.select("#SUCHIN_3").size() == 1) {
                            field.setDisplayName(field.getDisplayName().replace("oder ", ""));
                            JSONObject data = new JSONObject();
                            data.put(DATA_DISABLE_WHEN_SELECTED, "SUCHIN_3");
                            data.put(DATA_GROUP, "verbund");
                            field.setData(data);
                        } else {
                            continue;
                        }
                    }

                    fields.add(field);
                }
            } else if (row.select("select").size() == 0
                    && row.select("input[type=text]").size() == 3
                    && row.select("label").size() == 3) {
                // Three text inputs.
                // Year single/from/to or things like Band-/Heft-/Satznummer
                String name1 = row.select("label").get(0).text();
                String name2 = row.select("label").get(1).text();
                String name3 = row.select("label").get(2).text();
                Element input1 = row.select("input[type=text]").get(0);
                Element input2 = row.select("input[type=text]").get(1);
                Element input3 = row.select("input[type=text]").get(2);

                if (name2.contains("von") && name3.contains("bis")) {
                    TextSearchField field1 = new TextSearchField();
                    field1.setId(input1.id());
                    field1.setDisplayName(name1);
                    field1.setHint("");
                    field1.setData(selectableData);
                    fields.add(field1);

                    TextSearchField field2 = new TextSearchField();
                    field2.setId(input2.id());
                    field2.setDisplayName(name2.replace("von", "").trim() + " (Bereich)");
                    field2.setHint("von");
                    field2.setData(selectableData);
                    fields.add(field2);

                    TextSearchField field3 = new TextSearchField();
                    field3.setId(input3.id());
                    field3.setDisplayName(name3.replace("bis", "").trim() + " (Bereich)");
                    field3.setHint("bis");
                    field3.setHalfWidth(true);
                    field3.setData(selectableData);
                    fields.add(field3);
                } else {
                    TextSearchField field1 = new TextSearchField();
                    field1.setId(input1.id());
                    field1.setDisplayName(name1);
                    field1.setHint("");
                    field1.setData(selectableData);
                    fields.add(field1);

                    TextSearchField field2 = new TextSearchField();
                    field2.setId(input2.id());
                    field2.setDisplayName(name2);
                    field2.setHint("");
                    field2.setData(selectableData);
                    fields.add(field2);

                    TextSearchField field3 = new TextSearchField();
                    field3.setId(input3.id());
                    field3.setDisplayName(name3);
                    field3.setHint("");
                    field3.setData(selectableData);
                    fields.add(field3);
                }
            }
        }

        return fields;
    }

    @Override
    public String getShareUrl(String id, String title) {
        if (id.startsWith("http")) {
            return id;
        } else {
            return null;
        }
    }

    @Override
    public int getSupportFlags() {
        return SUPPORT_FLAG_ACCOUNT_PROLONG_ALL
                | SUPPORT_FLAG_ENDLESS_SCROLLING | SUPPORT_FLAG_WARN_RESERVATION_FEES;
    }

    @Override
    public void checkAccountData(Account account) throws IOException,
            JSONException, OpacErrorException {
        _start();

        login(account);
    }

    @Override
    public void setLanguage(String language) {
        // TODO Auto-generated method stub

    }

    @Override
    public Set<String> getSupportedLanguages() throws IOException {
        // TODO Auto-generated method stub
        return null;
    }

    private static void logInfo(String format, Object... args) {
        if (!LOGGER.isLoggable(Level.INFO)) {
            return;
        }
        String msg = String.format(format, args);
        LOGGER.log(Level.INFO, msg);
    }
    private static void logFine(String format, Object... args) {
        if (!LOGGER.isLoggable(Level.FINE)) {
            return;
        }
        String msg = String.format(format, args);
        LOGGER.log(Level.FINE, msg);
    }
}
