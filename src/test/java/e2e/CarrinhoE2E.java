package e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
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
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.openqa.selenium.Alert;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Testes de sistema do carrinho da Lanchonete.
 *
 * A suíte cobre os casos de maior risco de ponta a ponta, em vez de repetir todos os
 * casos da planilha CT-CR: o controle de acesso (CT-CR-01), a compra completa (CT-CR-07),
 * o valor gravado do pedido (CT-CR-08) e, como requisito não funcional de segurança,
 * a autoria do pedido (CT-CR-19). Os demais casos manipulam só a interface do carrinho
 * e continuam como testes manuais.
 *
 * Cada caso percorre a interface como um cliente (menu, login, carrinho, pagamento).
 * Quando o resultado só existe no banco, ele é conferido por JDBC. Os dados (clientes e
 * lanche) são criados por execução, com nomes únicos, em vez de pelo painel do admin
 * como na aba Preparação: o objeto do teste é o carrinho, e assim cada caso fica
 * independente e repetível.
 *
 * Casos que apontam defeito ficam com @Disabled citando a issue, como na regra de
 * triagem do Plano de Teste, seção 2.3.
 *
 * Pré-requisitos: aplicação no ar (docker-compose up), com o Postgres em
 * localhost:5432, e Chrome instalado. Rodar com: mvn verify -Pe2e
 */
class CarrinhoE2E {

    static final String BASE = "http://localhost:8080/view";
    static final String JDBC = "jdbc:postgresql://localhost:5432/lanchonete";
    static final String SENHA = "senha123";

    WebDriver driver;
    WebDriverWait espera;
    Connection banco;

    String sufixo, usuario, nomeLanche, prefixoPrint;
    int idCliente;
    int passo = 0;

    @BeforeEach
    void setUp(TestInfo info) throws SQLException {
        banco = DriverManager.getConnection(JDBC, "postgres", "123456");
        sufixo = String.valueOf(System.currentTimeMillis());
        usuario = "e2e" + sufixo;
        nomeLanche = "X-E2E-" + sufixo;
        prefixoPrint = info.getTestMethod().map(m -> m.getName()).orElse("teste");

        // com a lanchonete fechada, o menu não carrega os lanches
        executar("UPDATE tb_status_lanchonete SET status = 'ABERTO'");
        idCliente = inserirCliente(usuario);
        inserir("INSERT INTO tb_lanches (nm_lanche, descricao, valor_venda, fg_ativo) "
              + "VALUES ('" + nomeLanche + "', 'Lanche de teste', 10.00, 1) RETURNING id_lanche");

        ChromeOptions opcoes = new ChromeOptions();
        opcoes.addArguments("--headless=new", "--no-sandbox", "--disable-dev-shm-usage",
                            "--window-size=1366,900");
        driver = new ChromeDriver(opcoes);
        espera = new WebDriverWait(driver, Duration.ofSeconds(10));
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (driver != null) driver.quit();
        // desativa o lanche para o menu não acumular lanches de teste; os pedidos ficam como evidência
        executar("UPDATE tb_lanches SET fg_ativo = 0 WHERE nm_lanche = '" + nomeLanche + "'");
        banco.close();
    }

    // ------------------------------------------------------------------ casos

    @Test
    @DisplayName("CT-CR-01: acesso ao carrinho sem login")
    void ctCr01AcessoSemLogin() throws Exception {
        driver.get(BASE + "/carrinho/carrinho.html");

        // a tela de login avisa por alert quando chega com Action=TokenError
        String aviso = aceitarAlertaSeAparecer();
        assertTrue(aviso.contains("Refaça seu Login"), "aviso: " + aviso);
        // o carrinho faz duas verificações de token, e cada uma pode redirecionar
        aceitarAlertaSeAparecer();
        espera.until(ExpectedConditions.urlContains("/login/login.html"));
        print("redirecionado-para-login");
    }

    @Test
    @DisplayName("CT-CR-07: finalizar pedido com um item")
    void ctCr07FinalizarPedidoComUmItem() throws Exception {
        adicionarLancheAoCarrinho();
        fazerLogin();
        carregarCarrinho();
        assertEquals("R$ 10.00", total());

        abrirPagamento();
        escolherCreditoEmCasa();
        String mensagem = finalizar();

        assertTrue(mensagem.contains("Pedido Salvo com Sucesso"), "mensagem: " + mensagem);
        Pedido pedido = ultimoPedidoDoCliente();
        assertEquals(new BigDecimal("10.00"), pedido.valorTotal, "valor_total do pedido");
        assertEquals(1, pedido.quantidade, "quantidade do lanche no pedido");
    }

    @Test
    @Disabled("Lanchonete#1: valor total do pedido ignora a quantidade dos itens")
    @DisplayName("CT-CR-08: finalizar pedido com quantidade maior que 1")
    void ctCr08FinalizarPedidoComQuantidadeTres() throws Exception {
        adicionarLancheAoCarrinho();
        fazerLogin();
        carregarCarrinho();
        clicarNoItem("+");
        clicarNoItem("+");
        assertEquals("R$ 30.00", total());

        abrirPagamento();
        escolherCreditoEmCasa();
        String mensagem = finalizar();

        assertTrue(mensagem.contains("Pedido Salvo com Sucesso"), "mensagem: " + mensagem);
        Pedido pedido = ultimoPedidoDoCliente();
        assertEquals(3, pedido.quantidade, "quantidade do lanche no pedido");
        assertEquals(new BigDecimal("30.00"), pedido.valorTotal, "valor_total do pedido");
    }

    @Test
    @Disabled("Lanchonete#15: pedido é registrado em nome do cliente informado na requisição, não do cliente logado")
    @DisplayName("CT-CR-19 (segurança): cliente logado não registra pedido em nome de outro cliente")
    void ctCr19PedidoEmNomeDeOutroCliente() throws Exception {
        int idVitima = inserirCliente("vitima" + sufixo);
        adicionarLancheAoCarrinho();
        fazerLogin();
        carregarCarrinho();

        // o carrinho envia o id do cliente no corpo da requisição; um atacante troca
        // esse valor pelo console do navegador, e o teste faz o mesmo
        ((JavascriptExecutor) driver).executeScript("dados['id'] = " + idVitima + ";");
        abrirPagamento();
        escolherCreditoEmCasa();
        finalizar();

        assertEquals(0, pedidosDoCliente(idVitima), "pedidos registrados em nome da vítima");
    }

    // ------------------------------------------------------------ passos do fluxo

    /** Menu: espera o card do lanche carregar e clica em "Adicionar ao Carrinho". */
    void adicionarLancheAoCarrinho() throws IOException {
        driver.get(BASE + "/menu/menu.html");
        By botaoAdicionar = By.xpath(
            "//div[contains(@class,'divLanche')][.//h1[text()='" + nomeLanche + "']]"
          + "//button[text()='Adicionar ao Carrinho']");
        espera.until(ExpectedConditions.elementToBeClickable(botaoAdicionar)).click();
        espera.until(ExpectedConditions.alertIsPresent()).accept(); // "Lanche salvo!"
        print("lanche-adicionado");
    }

    /** Login: o servidor responde com a URL do carrinho e a página redireciona sozinha. */
    void fazerLogin() throws IOException {
        driver.get(BASE + "/login/login.html");
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("loginInput")))
              .sendKeys(usuario);
        driver.findElement(By.id("senhaInput")).sendKeys(SENHA);
        print("login-preenchido");
        driver.findElement(By.xpath("//button[normalize-space()='Entrar']")).click();
        espera.until(ExpectedConditions.urlContains("/carrinho/carrinho.html"));
    }

    /**
     * Carrinho: espera o total ser calculado e o nome do cliente chegar. O nome importa:
     * ele vem do getCliente, a mesma resposta que preenche o id do cliente enviado no
     * pedido. Finalizar antes disso mandaria o pedido sem id.
     */
    void carregarCarrinho() throws IOException {
        espera.until(ExpectedConditions.textMatches(By.id("valor1"), Pattern.compile("^R\\$ ")));
        espera.until(ExpectedConditions.textToBe(By.id("nome2"), "Cliente E2E"));
        print("carrinho");
    }

    void abrirPagamento() throws IOException {
        driver.findElement(By.xpath("//input[@value='Forma de pagamento']")).click();
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("conteudo2")));
        print("pagamento");
    }

    void escolherCreditoEmCasa() {
        driver.findElement(By.xpath("//input[@name='Pagamento'][@value='Crédito']")).click();
        // os dois radios de entrega têm o mesmo value; o rótulo é o que os distingue
        driver.findElement(By.xpath(
            "//input[@name='Entrega'][following-sibling::labe[text()='Em casa']]")).click();
    }

    /** Clica em "Finalizar" e devolve o texto do alert, se aparecer algum. */
    String finalizar() throws IOException {
        driver.findElement(By.xpath("//button[text()='Finalizar']")).click();
        String mensagem = aceitarAlertaSeAparecer();
        print("depois-de-finalizar");
        return mensagem;
    }

    // ------------------------------------------------------ elementos do carrinho

    By itemDoLanche() {
        return By.xpath("//div[contains(@class,'ItemPedido')][p[text()='" + nomeLanche + "']]");
    }

    void clicarNoItem(String botao) {
        driver.findElement(itemDoLanche()).findElement(By.xpath(".//button[text()='" + botao + "']")).click();
    }

    String total() {
        return driver.findElement(By.id("valor1")).getText();
    }

    // ---------------------------------------------------------------- verificação

    static class Pedido {
        BigDecimal valorTotal;
        int quantidade;
    }

    /** Último pedido do cliente de teste, com a quantidade do lanche de teste. */
    Pedido ultimoPedidoDoCliente() throws SQLException {
        String sql = "SELECT p.valor_total, lp.quantidade "
                   + "FROM tb_pedidos p "
                   + "JOIN tb_lanches_pedido lp ON lp.id_pedido = p.id_pedido "
                   + "JOIN tb_lanches l ON l.id_lanche = lp.id_lanche "
                   + "WHERE p.id_cliente = ? AND l.nm_lanche = ? "
                   + "ORDER BY p.id_pedido DESC LIMIT 1";
        try (PreparedStatement st = banco.prepareStatement(sql)) {
            st.setInt(1, idCliente);
            st.setString(2, nomeLanche);
            try (ResultSet rs = st.executeQuery()) {
                assertTrue(rs.next(), "nenhum pedido gravado para o cliente " + usuario);
                Pedido pedido = new Pedido();
                pedido.valorTotal = rs.getBigDecimal("valor_total");
                pedido.quantidade = rs.getInt("quantidade");
                return pedido;
            }
        }
    }

    int pedidosDoCliente(int id) throws SQLException {
        try (PreparedStatement st = banco.prepareStatement(
                "SELECT COUNT(*) FROM tb_pedidos WHERE id_cliente = ?")) {
            st.setInt(1, id);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    // ---------------------------------------------------------------- auxiliares

    /**
     * O comportamento correto, nos casos com defeito, pode ser recusar o pedido sem
     * alert. Por isso a espera aqui é curta e a ausência de alert não é erro.
     */
    String aceitarAlertaSeAparecer() {
        try {
            Alert alerta = new WebDriverWait(driver, Duration.ofSeconds(5))
                .until(ExpectedConditions.alertIsPresent());
            String texto = alerta.getText();
            alerta.accept();
            return texto;
        } catch (TimeoutException semAlerta) {
            return "";
        }
    }

    /** Cria um cliente ativo com endereço e senha SENHA; devolve o id. */
    int inserirCliente(String login) throws SQLException {
        int idEndereco = inserir(
            "INSERT INTO tb_enderecos (rua, bairro, numero, cidade, estado) "
          + "VALUES ('Rua Teste', 'Centro', 1, 'Rio de Janeiro', 'RJ') RETURNING id_endereco");
        // md5() do Postgres gera o mesmo hash que o EncryptadorMD5 compara no login
        return inserir(
            "INSERT INTO tb_clientes (nome, sobrenome, telefone, usuario, senha, fg_ativo, id_endereco) "
          + "VALUES ('Cliente', 'E2E', '21999999999', '" + login + "', md5('" + SENHA + "'), 1, "
          + idEndereco + ") RETURNING id_cliente");
    }

    void executar(String sql) throws SQLException {
        try (Statement st = banco.createStatement()) { st.executeUpdate(sql); }
    }

    int inserir(String sqlComReturning) throws SQLException {
        try (Statement st = banco.createStatement();
             ResultSet rs = st.executeQuery(sqlComReturning)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /** Salva um screenshot numerado em target/e2e-screenshots, com o nome do caso. */
    void print(String nome) throws IOException {
        Path pasta = Paths.get("target", "e2e-screenshots");
        Files.createDirectories(pasta);
        byte[] png = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
        Files.write(pasta.resolve(String.format("%s-%02d-%s.png", prefixoPrint, ++passo, nome)), png);
    }
}