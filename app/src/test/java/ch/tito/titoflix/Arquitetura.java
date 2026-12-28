package ch.tito.titoflix;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/** Faz valer o docs/ARQUITETURA.md: quem quebra uma regra quebra a compilacao. */
public class Arquitetura {
    /** Camada -> do que ela pode depender. "" e o pacote raiz (App). */
    static final Map<String, Set<String>> PODE =
            Map.of(
                    "regra", Set.of(),
                    "", Set.of(),
                    "dados", Set.of("regra"),
                    "servico", Set.of("", "regra", "dados"),
                    "tela", Set.of("", "regra", "dados", "servico"));

    static final Path RAIZ = Paths.get("src/main/java/ch/tito/titoflix");

    /** Nome relativo -> texto sem comentarios. */
    static Map<String, String> fontes() throws IOException {
        Map<String, String> m = new TreeMap<>();
        try (Stream<Path> s = Files.walk(RAIZ)) {
            for (Path p : s.filter(x -> x.toString().endsWith(".java")).toList())
                m.put(
                        RAIZ.relativize(p).toString().replace('\\', '/'),
                        ler(p).replaceAll("/\\*[^*]*\\*+(?:[^/*][^*]*\\*+)*/", " ")
                                .replaceAll("(?m)(^|[ ;{}])//.*$", "$1"));
        }
        assertTrue("fontes nao encontradas em " + RAIZ.toAbsolutePath(), m.size() > 20);
        return m;
    }

    static String ler(Path p) throws IOException {
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
    }

    static String camada(String arquivo) {
        int i = arquivo.lastIndexOf('/');
        return i < 0 ? "" : arquivo.substring(0, i);
    }

    static void proibir(String regra, String padrao, Predicado onde) throws IOException {
        Pattern p = Pattern.compile(padrao);
        List<String> erros = new ArrayList<>();
        for (Map.Entry<String, String> e : fontes().entrySet()) {
            if (!onde.vale(e.getKey())) continue;
            Matcher m = p.matcher(e.getValue());
            while (m.find()) erros.add(e.getKey() + ": " + m.group());
        }
        assertTrue(regra + "\n" + String.join("\n", erros), erros.isEmpty());
    }

    interface Predicado {
        boolean vale(String arquivo);
    }

    @Test
    public void cadaArquivoTemCamada() throws IOException {
        for (String f : fontes().keySet())
            assertTrue(f + " esta fora das camadas", PODE.containsKey(camada(f)));
        assertEquals(
                "so o App fica na raiz",
                List.of("App.java"),
                fontes().keySet().stream().filter(f -> camada(f).isEmpty()).toList());
    }

    @Test
    public void dependenciasSoParaBaixo() throws IOException {
        Pattern p = Pattern.compile("ch\\.tito\\.titoflix\\.(?:(\\w+)\\.)?([A-Z]\\w*|\\*)");
        List<String> erros = new ArrayList<>();
        for (Map.Entry<String, String> e : fontes().entrySet()) {
            String de = camada(e.getKey());
            Matcher m = p.matcher(e.getValue());
            while (m.find()) {
                String para = m.group(1) == null ? "" : m.group(1);
                if (m.group(2).equals("R") && de.equals("tela")) continue;
                if (!para.equals(de) && !PODE.get(de).contains(para))
                    erros.add(e.getKey() + " usa " + m.group());
            }
        }
        assertTrue("dependencia proibida\n" + String.join("\n", erros), erros.isEmpty());
    }

    @Test
    public void regraNaoConheceAndroid() throws IOException {
        proibir(
                "regra e Java puro",
                "\\b(android|androidx|org\\.json)\\.\\w+",
                f -> camada(f).equals("regra"));
    }

    @Test
    public void sqlSoEmDados() throws IOException {
        proibir(
                "SQL so no pacote dados",
                "\\b(rawQuery|execSQL|compileStatement|getWritableDatabase|getReadableDatabase)\\b",
                f -> !camada(f).equals("dados"));
    }

    @Test
    public void redeSoEmServico() throws IOException {
        proibir(
                "rede so no pacote servico (App so configura o cache)",
                "\\bopenConnection\\b|new Socket\\(",
                f -> !camada(f).equals("servico") && !f.equals("App.java"));
    }

    @Test
    public void janelasSoEmTela() throws IOException {
        proibir(
                "so telas falam com a pessoa",
                "\\b(AlertDialog|Toast|setContentView)\\b",
                f -> !camada(f).equals("tela"));
    }

    @Test
    public void nadaNoLog() throws IOException {
        proibir(
                "o log da TV e legivel por fora e os enderecos levam o login",
                "\\bandroid\\.util\\.Log\\b|(?<![\\w.])Log\\.[a-z]\\(|System\\.(out|err)|printStackTrace",
                f -> true);
    }

    @Test
    public void criptografiaEWebSemAtalho() throws IOException {
        proibir(
                "certificado sempre conferido; nada de navegador embutido",
                "\\b(X?509?TrustManager|TrustManager|HostnameVerifier|setHostnameVerifier|WebView)\\b",
                f -> true);
    }

    /** Tamanho dos arquivos grandes de hoje: podem encolher, nao crescer. O resto para em 700. */
    @Test
    public void arquivosNaoIncham() throws IOException {
        Map<String, Integer> divida =
                Map.of(
                        "tela/Principal.java", 1400,
                        "dados/Banco.java", 1150,
                        "tela/Exibir.java", 1000);
        List<String> erros = new ArrayList<>();
        for (String f : fontes().keySet()) {
            int n = Files.readAllLines(RAIZ.resolve(f)).size(), max = divida.getOrDefault(f, 700);
            if (n > max) erros.add(f + ": " + n + " linhas, limite " + max);
        }
        assertTrue("divida o arquivo\n" + String.join("\n", erros), erros.isEmpty());
    }

    /** O manifesto so expoe a porta de entrada. */
    @Test
    public void soOMenuEExportado() throws IOException {
        String m = ler(Paths.get("src/main/AndroidManifest.xml"));
        assertEquals(1, m.split("android:exported=\"true\"", -1).length - 1);
        assertTrue(m.contains("android:allowBackup=\"false\""));
    }
}
