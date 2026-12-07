package e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.openqa.selenium.Alert;
import org.openqa.selenium.By;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Testes de sistema da consulta do cardápio da Lanchonete (CT-CM).
 *
 * Automatiza os casos da planilha CT-CM em que o resultado depende do caminho
 * inteiro (banco, servlets, JavaScript do menu e o que o cliente vê): produtos
 * ativos com nome, descrição e preço (CT-CM-01 e 03), produtos inativos fora do
 * cardápio (CT-CM-02 e 04), alternância de categorias (CT-CM-05 e 06),
 * ingredientes por lanche (CT-CM-07 e 08) e loja fechada (CT-CM-11). Os casos de
 * recarga e de repetição de cliques (CT-CM-09, 10 e 12) continuam manuais.
 *
 * Requisito não funcional de segurança: o CT-CM-13 cadastra um lanche cujo nome
 * e descrição são marcação HTML com script e confere que o cardápio os mostra
 * como texto, sem executar nada no navegador do cliente (XSS armazenado).
 *
 * O CT-CM-14 é um caso novo, baseado em defeitos: o menu.js trata como erro do
 * servidor qualquer resposta que contenha a sequência "erro", então um produto
 * legítimo com "bezerro" ou "ferro" na descrição derruba o cardápio inteiro.
 *
 * A massa é criada por JDBC a cada execução, com nomes únicos, em vez da massa
 * fixa QA-TM da execução manual: assim cada caso é independente e repetível no
 * mesmo banco. No fim, os produtos criados são desativados, para o cardápio não
 * acumular itens de teste, e a loja volta a ABERTO.
 *
 * Casos que apontam defeito ficam com @Disabled citando a issue, como na regra
 * de triagem do Plano de Teste, seção 2.3.
 *
 * Pré-requisitos: aplicação no ar (docker-compose up), com o Postgres na porta
 * 5432, e Chrome instalado. Rodar com: mvn verify -Pe2e -Dit.test=CardapioE2E
 * (o endereço sai de -Dlanchonete.host, com localhost como padrão).
 */
class CardapioE2E {

    static final String HOST = System.getProperty("lanchonete.host", "localhost");
    static final String BASE = "http://" + HOST + ":8080/view";
    static final String JDBC = "jdbc:postgresql://" + HOST + ":5432/lanchonete";

    WebDriver driver;
    WebDriverWait espera;
    Connection banco;

    String sufixo, prefixoPrint;
    String lanche1, lanche2, lancheInativo, suco, refri, bebidaInativa, pao, queijo;
    int passo = 0;

    @BeforeEach
    void setUp(TestInfo info) throws SQLException {
        banco = DriverManager.getConnection(JDBC, "postgres", "123456");
        sufixo = String.valueOf(System.currentTimeMillis());
        prefixoPrint = info.getTestMethod().map(m -> m.getName()).orElse("teste");

        // com a lanchonete fechada, o menu não carrega os produtos
        abrirLoja();

        // massa equivalente à QA-TM da execução manual, com nomes únicos
        lanche1 = "CM-X1-" + sufixo;
        lanche2 = "CM-X2-" + sufixo;
        lancheInativo = "CM-X0-" + sufixo;
        suco = "CM-Suco-" + sufixo;
        refri = "CM-Refri-" + sufixo;
        bebidaInativa = "CM-B0-" + sufixo;
        pao = "CM-Pao-" + sufixo;
        queijo = "CM-Queijo-" + sufixo;

        int idX1 = inserirLanche(lanche1, "Teste lanche um", "10.00", 1);
        int idX2 = inserirLanche(lanche2, "Teste lanche dois", "12.50", 1);
        inserirLanche(lancheInativo, "Teste lanche inativo", "9.00", 0);
        inserirBebida(suco, "Teste suco", "5.00", "suco", 1);
        inserirBebida(refri, "Teste refri", "7.50", "refrigerante", 1);
        inserirBebida(bebidaInativa, "Teste bebida inativa", "4.00", "suco", 0);
        int idPao = inserirIngrediente(pao);
        int idQueijo = inserirIngrediente(queijo);
        vincular(idX1, idPao);
        vincular(idX1, idQueijo);
        vincular(idX2, idQueijo);

        ChromeOptions opcoes = new ChromeOptions();
        opcoes.addArguments("--headless=new", "--no-sandbox", "--disable-dev-shm-usage",
                            "--window-size=1366,900");
        driver = new ChromeDriver(opcoes);
        espera = new WebDriverWait(driver, Duration.ofSeconds(10));
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (driver != null) driver.quit();
        // desativa a massa deste caso, para o menu não acumular produtos de teste
        try (PreparedStatement st = banco.prepareStatement(
                "UPDATE tb_lanches SET fg_ativo = 0 WHERE nm_lanche LIKE ?")) {
            st.setString(1, "%" + sufixo);
            st.executeUpdate();
        }
        try (PreparedStatement st = banco.prepareStatement(
                "UPDATE tb_bebidas SET fg_ativo = 0 WHERE nm_bebida LIKE ?")) {
            st.setString(1, "%" + sufixo);
            st.executeUpdate();
        }
        abrirLoja();
        banco.close();
    }

    // ------------------------------------------------------------------ casos

    @Test
    @DisplayName("CT-CM-01: lanches ativos com nome, descrição e preço corretos")
    void ctCm01LanchesAtivos() throws IOException {
        abrirCardapio();

        assertTrue(visivel("screen"), "categoria Lanches visível");
        assertFalse(visivel("screenBebidas"), "categoria Bebidas oculta");
        assertFalse(visivel("screenPorcoes"), "categoria Porções oculta");

        WebElement x1 = cartao(lanche1);
        assertEquals("Teste lanche um", descricao(x1));
        assertEquals(10.00, preco(x1), 0.001);
        WebElement x2 = cartao(lanche2);
        assertEquals("Teste lanche dois", descricao(x2));
        assertEquals(12.50, preco(x2), 0.001);
        print("lanches");
    }

    @Test
    @DisplayName("CT-CM-02: lanche inativo não aparece no cardápio")
    void ctCm02LancheInativo() throws IOException {
        abrirCardapio();

        assertEquals(0, cartoes(lancheInativo).size(), "cartões do lanche inativo");
        assertEquals(1, cartoes(lanche1).size(), "cartões do lanche ativo X1");
        assertEquals(1, cartoes(lanche2).size(), "cartões do lanche ativo X2");
        print("sem-inativo");
    }

    @Test
    @DisplayName("CT-CM-03 e 04: bebidas ativas com descrição, preço e tipo; inativa fora do cardápio")
    void ctCm03e04Bebidas() throws IOException {
        abrirCardapio();
        clicarCategoria("Bebidas");

        assertFalse(visivel("screen"), "categoria Lanches oculta");
        assertTrue(visivel("screenBebidas"), "categoria Bebidas visível");
        assertFalse(visivel("screenPorcoes"), "categoria Porções oculta");

        WebElement cartaoSuco = cartao(suco);
        assertEquals("Teste suco", descricao(cartaoSuco));
        assertEquals(5.00, preco(cartaoSuco), 0.001);
        assertEquals("Tipo: Suco", botoes(cartaoSuco).get(0));
        WebElement cartaoRefri = cartao(refri);
        assertEquals("Teste refri", descricao(cartaoRefri));
        assertEquals(7.50, preco(cartaoRefri), 0.001);
        assertEquals("Tipo: Refrigerante", botoes(cartaoRefri).get(0));

        assertEquals(0, cartoes(bebidaInativa).size(), "cartões da bebida inativa");
        print("bebidas");
    }

    @Test
    @DisplayName("CT-CM-05 e 06: alternância entre Lanches, Bebidas e Porções")
    void ctCm05e06AlternanciaDeCategorias() throws IOException {
        abrirCardapio();
        int cartoesDeLanche = driver.findElements(By.cssSelector("#screen .divLanche")).size();

        clicarCategoria("Bebidas");
        assertEquals(Arrays.asList(false, true, false), categoriasVisiveis());

        clicarCategoria("Porções");
        assertEquals(Arrays.asList(false, false, true), categoriasVisiveis());
        assertTrue(driver.findElement(By.id("screenPorcoes")).getText().contains("Em Breve"),
                   "mensagem de Porções");
        print("porcoes");

        clicarCategoria("Lanches");
        assertEquals(Arrays.asList(true, false, false), categoriasVisiveis());
        // voltar à categoria não recarrega nem duplica os cartões
        assertEquals(cartoesDeLanche, driver.findElements(By.cssSelector("#screen .divLanche")).size());
        assertEquals(1, cartoes(lanche1).size());
        print("de-volta-a-lanches");
    }

    @Test
    @DisplayName("CT-CM-07 e 08: ingredientes de cada lanche, sem contaminar o outro cartão")
    void ctCm07e08Ingredientes() throws IOException {
        abrirCardapio();

        verIngredientes(lanche1);
        esperarDescricao(lanche1, pao);
        assertEquals(conjunto(pao, queijo), ingredientes(cartao(lanche1)));
        assertEquals("Teste lanche dois", descricao(cartao(lanche2)), "X2 mantém a descrição");
        assertEquals(10.00, preco(cartao(lanche1)), 0.001, "preço de X1 não muda");
        print("ingredientes-x1");

        verIngredientes(lanche2);
        esperarDescricao(lanche2, queijo);
        assertEquals(conjunto(queijo), ingredientes(cartao(lanche2)));
        assertEquals(conjunto(pao, queijo), ingredientes(cartao(lanche1)), "X1 mantém os seus");
        print("ingredientes-x2");
    }

    @Test
    @DisplayName("CT-CM-11: cardápio com a loja fechada")
    void ctCm11LojaFechada() throws Exception {
        executar("INSERT INTO tb_status_lanchonete (status) VALUES ('FECHADO')");

        driver.get(BASE + "/menu/menu.html");
        Alert alerta = espera.until(ExpectedConditions.alertIsPresent());
        String aviso = alerta.getText();
        alerta.accept();
        assertEquals("A lanchonete está fechada no momento. Por favor, tente novamente mais tarde.", aviso);

        clicarCategoria("Lanches");
        clicarCategoria("Bebidas");
        assertEquals(0, driver.findElements(By.cssSelector(".divLanche")).size(), "cartões carregados");
        print("loja-fechada");
    }

    @Test
    @DisplayName("CT-CM-13 (segurança): nome e descrição com HTML são exibidos como texto (XSS armazenado)")
    void ctCm13NomeComHtmlNaoExecuta() throws Exception {
        // tb_lanches.nm_lanche aceita 30 caracteres: 18 de marcação + 5 do sufixo.
        // O payload evita a sequência "erro" (como em onerror) por causa do defeito do CT-CM-14.
        String nome = "<svg onload=xss=1>" + sufixo.substring(sufixo.length() - 5);
        String desc = "<script>window.xss=2</script>";
        inserirLanche(nome, desc, "8.00", 1);
        try {
            abrirCardapio();

            WebElement cartao = cartao(nome);
            assertEquals(desc, descricao(cartao), "descrição exibida literalmente");
            assertEquals(0, cartao.findElements(By.tagName("script")).size(), "script injetado no cartão");
            assertEquals(0, cartao.findElements(By.cssSelector("h1 svg")).size(), "svg injetado no título");
            Object marcador = ((org.openqa.selenium.JavascriptExecutor) driver).executeScript("return window.xss;");
            assertEquals(null, marcador, "código do produto executado no navegador");
            print("html-como-texto");
        } finally {
            try (PreparedStatement st = banco.prepareStatement(
                    "UPDATE tb_lanches SET fg_ativo = 0 WHERE nm_lanche = ?")) {
                st.setString(1, nome);
                st.executeUpdate();
            }
        }
    }

    @Test
    @Disabled("Lanchonete#22: cardápio inteiro deixa de carregar quando algum produto tem \"erro\" no texto")
    @DisplayName("CT-CM-14: produto com \"erro\" na descrição não impede o cardápio de carregar")
    void ctCm14DescricaoComSequenciaErro() throws Exception {
        // descrição legítima que contém a sequência "erro" (bez-ERRO)
        String nome = "CM-Bezerro-" + sufixo;
        inserirLanche(nome, "Hambúrguer de bezerro na chapa", "15.00", 1);
        try {
            driver.get(BASE + "/menu/menu.html");
            String aviso = "";
            try {
                Alert alerta = new WebDriverWait(driver, Duration.ofSeconds(5))
                        .until(ExpectedConditions.alertIsPresent());
                aviso = alerta.getText();
                alerta.accept();
            } catch (TimeoutException semAlerta) {
                // esperado: nenhum alerta ao abrir o cardápio
            }
            print("cardapio-com-bezerro");

            assertEquals("", aviso, "alerta exibido ao abrir o cardápio");
            espera.until(ExpectedConditions.presenceOfElementLocated(porTitulo(nome)));
            assertEquals(1, cartoes(lanche1).size(), "cartão de outro lanche ativo");
        } finally {
            try (PreparedStatement st = banco.prepareStatement(
                    "UPDATE tb_lanches SET fg_ativo = 0 WHERE nm_lanche = ?")) {
                st.setString(1, nome);
                st.executeUpdate();
            }
        }
    }

    // ------------------------------------------------------------ passos do fluxo

    /** Abre o menu e espera os cartões da massa deste caso carregarem. */
    void abrirCardapio() {
        driver.get(BASE + "/menu/menu.html");
        espera.until(ExpectedConditions.presenceOfElementLocated(porTitulo(lanche1)));
        // as bebidas chegam por outra requisição; o cartão existe mesmo com a categoria oculta
        espera.until(ExpectedConditions.presenceOfElementLocated(porTitulo(suco)));
    }

    /** O link é javascript:, executado de forma assíncrona; espera a categoria aparecer. */
    void clicarCategoria(String nome) {
        driver.findElement(By.xpath("//div[@class='opcoes']/a[normalize-space()='" + nome + "']")).click();
        String tela = nome.equals("Lanches") ? "screen" : nome.equals("Bebidas") ? "screenBebidas" : "screenPorcoes";
        espera.until(d -> d.findElement(By.id(tela)).isDisplayed());
    }

    void verIngredientes(String lanche) {
        cartao(lanche).findElement(By.xpath(".//button[text()='Veja os Ingredientes']")).click();
    }

    void esperarDescricao(String lanche, String trecho) {
        espera.until(d -> descricao(cartao(lanche)).contains(trecho));
    }

    // ------------------------------------------------------ elementos do cardápio

    By porTitulo(String nome) {
        return By.xpath("//div[contains(@class,'divLanche')][.//h1[@class='tituloLanche'][text()="
                      + literalXpath(nome) + "]]");
    }

    List<WebElement> cartoes(String nome) {
        return driver.findElements(porTitulo(nome));
    }

    WebElement cartao(String nome) {
        List<WebElement> encontrados = cartoes(nome);
        assertEquals(1, encontrados.size(), "cartões com o título " + nome);
        return encontrados.get(0);
    }

    /** Texto da descrição; usa textContent para ler também cartões de categorias ocultas. */
    String descricao(WebElement cartao) {
        return cartao.findElement(By.className("textoDescricao")).getAttribute("textContent").trim();
    }

    /** O preço é exibido como "R$ " + o número da API, sem formatação fixa de casas. */
    double preco(WebElement cartao) {
        String texto = cartao.findElement(By.className("preco")).getAttribute("textContent").trim();
        assertTrue(texto.startsWith("R$ "), "preço: " + texto);
        return Double.parseDouble(texto.substring(3));
    }

    List<String> botoes(WebElement cartao) {
        return cartao.findElements(By.className("botaoLanche")).stream()
                     .map(b -> b.getAttribute("textContent").trim()).collect(Collectors.toList());
    }

    /** O menu lista os ingredientes no lugar da descrição, um por linha, como "-nome". */
    Set<String> ingredientes(WebElement cartao) {
        // getText (texto renderizado) preserva as quebras de linha, que o innerText vira <br>
        String texto = cartao.findElement(By.className("textoDescricao")).getText();
        return Arrays.stream(texto.split("\\r?\\n"))
                     .map(String::trim).filter(l -> !l.isEmpty())
                     .map(l -> l.startsWith("-") ? l.substring(1) : l)
                     .collect(Collectors.toSet());
    }

    boolean visivel(String id) {
        return driver.findElement(By.id(id)).isDisplayed();
    }

    List<Boolean> categoriasVisiveis() {
        return Arrays.asList(visivel("screen"), visivel("screenBebidas"), visivel("screenPorcoes"));
    }

    static Set<String> conjunto(String... itens) {
        return new HashSet<>(Arrays.asList(itens));
    }

    /** Literal XPath 1.0 para textos que podem conter aspas. */
    static String literalXpath(String s) {
        if (!s.contains("'")) return "'" + s + "'";
        if (!s.contains("\"")) return "\"" + s + "\"";
        return "concat('" + s.replace("'", "',\"'\",'") + "')";
    }

    // ---------------------------------------------------------------- massa (JDBC)

    void abrirLoja() throws SQLException {
        executar("INSERT INTO tb_status_lanchonete (status) VALUES ('ABERTO')");
    }

    int inserirLanche(String nome, String descricao, String valor, int ativo) throws SQLException {
        try (PreparedStatement st = banco.prepareStatement(
                "INSERT INTO tb_lanches (nm_lanche, descricao, valor_venda, fg_ativo) "
              + "VALUES (?, ?, CAST(? AS NUMERIC), ?) RETURNING id_lanche")) {
            st.setString(1, nome);
            st.setString(2, descricao);
            st.setString(3, valor);
            st.setInt(4, ativo);
            return primeiro(st);
        }
    }

    void inserirBebida(String nome, String descricao, String valor, String tipo, int ativo) throws SQLException {
        try (PreparedStatement st = banco.prepareStatement(
                "INSERT INTO tb_bebidas (nm_bebida, descricao, quantidade, valor_compra, valor_venda, tipo, fg_ativo) "
              + "VALUES (?, ?, 10, 1.00, CAST(? AS NUMERIC), ?, ?) RETURNING id_bebida")) {
            st.setString(1, nome);
            st.setString(2, descricao);
            st.setString(3, valor);
            st.setString(4, tipo);
            st.setInt(5, ativo);
            primeiro(st);
        }
    }

    int inserirIngrediente(String nome) throws SQLException {
        try (PreparedStatement st = banco.prepareStatement(
                "INSERT INTO tb_ingredientes (nm_ingrediente, descricao, quantidade, valor_compra, valor_venda, tipo, fg_ativo) "
              + "VALUES (?, 'Ingrediente de teste', 10, 1.00, 2.00, 'outros', 1) RETURNING id_ingrediente")) {
            st.setString(1, nome);
            return primeiro(st);
        }
    }

    void vincular(int idLanche, int idIngrediente) throws SQLException {
        try (PreparedStatement st = banco.prepareStatement(
                "INSERT INTO tb_ingredientes_lanche (id_lanche, id_ingrediente, quantidade) VALUES (?, ?, 1)")) {
            st.setInt(1, idLanche);
            st.setInt(2, idIngrediente);
            st.executeUpdate();
        }
    }

    void executar(String sql) throws SQLException {
        try (Statement st = banco.createStatement()) { st.executeUpdate(sql); }
    }

    static int primeiro(PreparedStatement st) throws SQLException {
        try (ResultSet rs = st.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    // ---------------------------------------------------------------- evidência

    /** Salva um screenshot numerado em target/e2e-screenshots, com o nome do caso. */
    void print(String nome) throws IOException {
        Path pasta = Paths.get("target", "e2e-screenshots");
        Files.createDirectories(pasta);
        byte[] png = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
        Files.write(pasta.resolve(String.format("%s-%02d-%s.png", prefixoPrint, ++passo, nome)), png);
    }
}
