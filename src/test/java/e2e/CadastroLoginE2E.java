package e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.openqa.selenium.Alert;
import org.openqa.selenium.By;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Testes de sistema do cadastro e do login do cliente da Lanchonete.
 *
 * A suite automatiza os casos manuais CT-AL de maior risco, em vez de repetir a planilha
 * inteira: o cadastro valido (CT-AL-01), o login logo depois dele (CT-AL-02), a recusa do
 * login sem dados (CT-AL-13) e dois casos que apontam defeito de seguranca -- a perda de
 * acesso do dono da conta quando o usuario e duplicado (CT-AL-07) e o token que sobrevive
 * ao logout (CT-AL-17). Os demais casos CT-AL conferem mensagens de formulario e seguem
 * como testes manuais.
 *
 * Cada caso percorre a interface como um cliente faria (formulario de cadastro, tela de
 * login, carrinho). O que so existe no banco -- o hash da senha, a linha do endereco, as
 * linhas de tb_tokens -- e conferido por JDBC, porque a interface nao mostra nada disso.
 *
 * Os dados nascem com um sufixo por execucao, de modo que cada caso cria o proprio cliente
 * e dois casos nunca disputam o mesmo nome de usuario. Os clientes ficam no banco como
 * evidencia; os tokens sao apagados no fim, para tb_tokens nao crescer a cada execucao.
 *
 * Casos que apontam defeito ficam com @Disabled citando a issue, como na regra de triagem
 * do Plano de Teste, secao 2.3.
 *
 * Pre-requisitos: aplicacao no ar (docker-compose up) e Chrome instalado.
 * Rodar com: mvn verify -Pe2e
 * Se a aplicacao nao estiver em localhost -- por exemplo, rodando no WSL e o teste no
 * Windows -- passar o endereco: mvn verify -Pe2e -Dlanchonete.host=172.17.53.3
 */
class CadastroLoginE2E {

    static final String HOST = System.getProperty("lanchonete.host", "localhost");
    static final String BASE = "http://" + HOST + ":8080/view";
    static final String JDBC = "jdbc:postgresql://" + HOST + ":5432/lanchonete";

    static final String SENHA = "senha123";
    static final String OUTRA_SENHA = "OutraSenha456";

    WebDriver driver;
    WebDriverWait espera;
    Connection banco;

    String sufixo, usuario, rua, prefixoPrint;
    int passo = 0;

    @BeforeEach
    void setUp(TestInfo info) throws SQLException {
        banco = DriverManager.getConnection(JDBC, "postgres", "123456");
        sufixo = String.valueOf(System.currentTimeMillis());
        usuario = "al" + sufixo;
        // rua unica por execucao: DaoCliente reaproveita um endereco identico que ja exista,
        // e o caso CT-AL-01 confere a linha de endereco criada por este cadastro
        rua = "Rua AL " + sufixo;
        prefixoPrint = info.getTestMethod().map(m -> m.getName()).orElse("teste");

        ChromeOptions opcoes = new ChromeOptions();
        opcoes.addArguments("--headless=new", "--no-sandbox", "--disable-dev-shm-usage",
                            "--window-size=1366,900");
        driver = new ChromeDriver(opcoes);
        espera = new WebDriverWait(driver, Duration.ofSeconds(10));
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (driver != null) driver.quit();
        apagarTokensDosClientesDoTeste();
        banco.close();
    }

    // ------------------------------------------------------------------ casos

    @Test
    @DisplayName("CT-AL-01: cadastro valido com todos os campos")
    void ctAl01CadastroValido() throws Exception {
        preencherCadastro(usuario, SENHA);
        String mensagem = cadastrar();

        assertTrue(mensagem.contains("Usuário Cadastrado!"), "mensagem: " + mensagem);
        espera.until(ExpectedConditions.urlContains("/login/login.html"));

        assertEquals(1, clientesComUsuario(usuario), "clientes gravados com esse usuario");
        ClienteGravado cliente = clienteGravado(usuario);
        assertEquals(1, cliente.fgAtivo, "fg_ativo do cliente");
        // a senha nao pode ficar em claro: o insert passa por MD5() no banco
        assertEquals(md5NoBanco(SENHA), cliente.senha, "senha gravada");
        // id_endereco preenchido, com os dados do segundo formulario da tela
        assertNotNull(cliente.idEndereco, "id_endereco do cliente");
        assertEquals(rua, cliente.rua, "rua do endereco");
        assertEquals(101, cliente.numero, "numero do endereco");
        assertEquals("RJ", cliente.estado, "estado do endereco");
    }

    @Test
    @DisplayName("CT-AL-02: login logo apos o cadastro")
    void ctAl02LoginDepoisDoCadastro() throws Exception {
        // o cadastro e feito pela interface, e nao por SQL: o que este caso verifica e que
        // a senha gravada pelo cadastro e aceita pelo login, dois caminhos que calculam o
        // MD5 em lugares diferentes (MD5() do Postgres no insert, EncryptadorMD5 no login)
        preencherCadastro(usuario, SENHA);
        cadastrar();
        espera.until(ExpectedConditions.urlContains("/login/login.html"));

        fazerLogin(usuario, SENHA);

        Cookie token = driver.manage().getCookieNamed("token");
        assertNotNull(token, "cookie token depois do login");
        int idCliente = clienteGravado(usuario).idCliente;
        // formato do token: <id_cliente>-<instante ISO-8601>
        assertTrue(token.getValue().matches("^" + idCliente + "-\\d{4}-\\d{2}-\\d{2}T.*Z$"),
                   "token: " + token.getValue());
        assertEquals(1, tokensIguaisA(token.getValue()), "o token do cookie esta em tb_tokens");
    }

    @Test
    @DisplayName("CT-AL-13: login com os campos vazios")
    void ctAl13LoginComCamposVazios() throws Exception {
        int tokensAntes = totalDeTokens();

        preencherLogin("", "");
        String mensagem = entrar();

        assertTrue(mensagem.contains("Digite as Informações!"), "mensagem: " + mensagem);
        assertTrue(driver.getCurrentUrl().contains("/login/login.html"),
                   "a pagina deveria continuar no login, e esta em " + driver.getCurrentUrl());
        // a tela nem chega a chamar o servidor, entao nenhum token e emitido
        assertEquals(tokensAntes, totalDeTokens(), "linhas em tb_tokens");
    }

    @Test
    @Disabled("Lanchonete#8: cadastro duplicado tira o acesso do dono da conta")
    @DisplayName("CT-AL-07 (seguranca): login do primeiro cadastro depois da duplicacao")
    void ctAl07LoginDoPrimeiroCadastroAposDuplicacao() throws Exception {
        preencherCadastro(usuario, SENHA);
        cadastrar();
        espera.until(ExpectedConditions.urlContains("/login/login.html"));

        // o cadastro nao recusa um usuario que ja existe; quem chega depois escolhe a senha
        preencherCadastro(usuario, OUTRA_SENHA);
        cadastrar();
        espera.until(ExpectedConditions.urlContains("/login/login.html"));
        assertEquals(2, clientesComUsuario(usuario), "clientes gravados com esse usuario");

        preencherLogin(usuario, SENHA);
        String mensagem = entrar();

        assertEquals("", mensagem, "o login do dono da conta nao deveria dar erro");
        espera.until(ExpectedConditions.urlContains("/carrinho/carrinho.html"));
    }

    @Test
    @Disabled("Lanchonete#11: logout remove so o token apresentado; os outros continuam valendo")
    @DisplayName("CT-AL-17 (seguranca): logout encerra as sessoes do cliente")
    void ctAl17TokenAntigoDepoisDoLogout() throws Exception {
        inserirCliente(usuario);
        int idCliente = clienteGravado(usuario).idCliente;

        fazerLogin(usuario, SENHA);
        String tokenA = driver.manage().getCookieNamed("token").getValue();

        // apagar os cookies deixa o navegador no estado de quem nunca entrou, como um
        // segundo dispositivo do mesmo cliente; o token A continua gravado no banco
        driver.manage().deleteAllCookies();
        fazerLogin(usuario, SENHA);
        String tokenB = driver.manage().getCookieNamed("token").getValue();
        assertEquals(2, tokensDoCliente(idCliente), "tokens do cliente depois de dois logins");

        fazerLogout();

        assertEquals(0, tokensDoCliente(idCliente),
                     "tokens do cliente depois do logout (A=" + tokenA + ", B=" + tokenB + ")");
        // e a sessao antiga tambem nao deveria mais abrir o carrinho
        driver.manage().addCookie(new Cookie("token", tokenA));
        driver.get(BASE + "/carrinho/carrinho.html");
        aceitarAlertaSeAparecer();
        aceitarAlertaSeAparecer();
        espera.until(ExpectedConditions.urlContains("/login/login.html"));
        print("carrinho-com-token-antigo");
    }

    // ------------------------------------------------------------ passos do fluxo

    /** Preenche os dois formularios da tela de cadastro, sem enviar. */
    void preencherCadastro(String login, String senha) throws IOException {
        driver.get(BASE + "/cadastro/cadastro.html");
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.name("nome")))
              .sendKeys("Cliente");
        driver.findElement(By.name("sobrenome")).sendKeys("AL");
        driver.findElement(By.name("telefone")).sendKeys("21999999999");
        driver.findElement(By.name("usuario")).sendKeys(login);
        driver.findElement(By.name("senha")).sendKeys(senha);
        driver.findElement(By.name("rua")).sendKeys(rua);
        driver.findElement(By.name("numero")).sendKeys("101");
        driver.findElement(By.name("bairro")).sendKeys("Centro");
        driver.findElement(By.name("complemento")).sendKeys("apto 1");
        driver.findElement(By.name("cidade")).sendKeys("Rio de Janeiro");
        new Select(driver.findElement(By.id("UF"))).selectByValue("RJ");
        print("cadastro-preenchido");
    }

    /** Clica em "Cadastrar" e devolve o texto do alert, se aparecer algum. */
    String cadastrar() throws IOException {
        driver.findElement(By.xpath("//button[normalize-space()='Cadastrar']")).click();
        String mensagem = aceitarAlertaSeAparecer();
        print("depois-de-cadastrar");
        return mensagem;
    }

    /** Abre a tela de login e preenche o que foi informado; "" deixa o campo vazio. */
    void preencherLogin(String login, String senha) throws IOException {
        driver.get(BASE + "/login/login.html");
        espera.until(ExpectedConditions.visibilityOfElementLocated(By.id("loginInput")));
        if (!login.isEmpty()) driver.findElement(By.id("loginInput")).sendKeys(login);
        if (!senha.isEmpty()) driver.findElement(By.id("senhaInput")).sendKeys(senha);
        print("login-preenchido");
    }

    /** Clica em "Entrar" e devolve o texto do alert, se aparecer algum. */
    String entrar() throws IOException {
        driver.findElement(By.xpath("//button[normalize-space()='Entrar']")).click();
        String mensagem = aceitarAlertaSeAparecer();
        print("depois-de-entrar");
        return mensagem;
    }

    /**
     * Login que precisa dar certo: o servidor responde com a URL do carrinho e a pagina
     * redireciona sozinha, sem alert, por isso aqui nao se espera por alert nenhum.
     */
    void fazerLogin(String login, String senha) throws IOException {
        preencherLogin(login, senha);
        driver.findElement(By.xpath("//button[normalize-space()='Entrar']")).click();
        espera.until(ExpectedConditions.urlContains("/carrinho/carrinho.html"));
        print("logado");
    }

    /** Sai pelo botao do carrinho: o alert "Deslogado" e a volta para a home. */
    void fazerLogout() throws IOException {
        espera.until(ExpectedConditions.elementToBeClickable(
            By.xpath("//button[normalize-space()='Logout']"))).click();
        aceitarAlertaSeAparecer();
        espera.until(ExpectedConditions.urlContains("/home/home.html"));
        print("depois-do-logout");
    }

    // ---------------------------------------------------------------- verificacao

    static class ClienteGravado {
        int idCliente;
        String senha;
        int fgAtivo;
        Integer idEndereco;
        String rua, estado;
        int numero;
    }

    /** Cliente gravado com esse usuario, junto com o endereco apontado por ele. */
    ClienteGravado clienteGravado(String login) throws SQLException {
        String sql = "SELECT c.id_cliente, c.senha, c.fg_ativo, c.id_endereco, "
                   + "e.rua, e.numero, e.estado "
                   + "FROM tb_clientes c LEFT JOIN tb_enderecos e ON e.id_endereco = c.id_endereco "
                   + "WHERE c.usuario = ? ORDER BY c.id_cliente DESC LIMIT 1";
        try (PreparedStatement st = banco.prepareStatement(sql)) {
            st.setString(1, login);
            try (ResultSet rs = st.executeQuery()) {
                assertTrue(rs.next(), "nenhum cliente gravado com o usuario " + login);
                ClienteGravado cliente = new ClienteGravado();
                cliente.idCliente = rs.getInt("id_cliente");
                cliente.senha = rs.getString("senha");
                cliente.fgAtivo = rs.getInt("fg_ativo");
                int idEndereco = rs.getInt("id_endereco");
                cliente.idEndereco = rs.wasNull() ? null : idEndereco;
                cliente.rua = rs.getString("rua");
                cliente.numero = rs.getInt("numero");
                cliente.estado = rs.getString("estado");
                return cliente;
            }
        }
    }

    int clientesComUsuario(String login) throws SQLException {
        return contar("SELECT COUNT(*) FROM tb_clientes WHERE usuario = ?", login);
    }

    int tokensIguaisA(String token) throws SQLException {
        return contar("SELECT COUNT(*) FROM tb_tokens WHERE token = ?", token);
    }

    /** Tokens do cliente: o valor do token comeca com o id dele e um hifen. */
    int tokensDoCliente(int idCliente) throws SQLException {
        return contar("SELECT COUNT(*) FROM tb_tokens WHERE token LIKE ?", idCliente + "-%");
    }

    int totalDeTokens() throws SQLException {
        try (Statement st = banco.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM tb_tokens")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    int contar(String sql, String parametro) throws SQLException {
        try (PreparedStatement st = banco.prepareStatement(sql)) {
            st.setString(1, parametro);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** MD5 calculado pelo proprio banco, o mesmo que o insert do cadastro usa. */
    String md5NoBanco(String texto) throws SQLException {
        try (PreparedStatement st = banco.prepareStatement("SELECT md5(?)")) {
            st.setString(1, texto);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    // ---------------------------------------------------------------- auxiliares

    /**
     * Um caso que da certo nao gera alert nenhum, e um caso com defeito pode nao gerar.
     * Por isso a espera aqui e curta e a ausencia de alert nao e erro.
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

    /**
     * Cria direto no banco um cliente ativo com a senha SENHA, para os casos em que o
     * cadastro nao e o objeto do teste. O md5() do Postgres gera o mesmo hash que o
     * EncryptadorMD5 compara no login.
     */
    void inserirCliente(String login) throws SQLException {
        int idEndereco = inserir(
            "INSERT INTO tb_enderecos (rua, bairro, numero, cidade, estado) "
          + "VALUES ('" + rua + "', 'Centro', 101, 'Rio de Janeiro', 'RJ') RETURNING id_endereco");
        inserir(
            "INSERT INTO tb_clientes (nome, sobrenome, telefone, usuario, senha, fg_ativo, id_endereco) "
          + "VALUES ('Cliente', 'AL', '21999999999', '" + login + "', md5('" + SENHA + "'), 1, "
          + idEndereco + ") RETURNING id_cliente");
    }

    /** Apaga os tokens emitidos para os clientes criados por este caso. */
    void apagarTokensDosClientesDoTeste() throws SQLException {
        try (PreparedStatement st = banco.prepareStatement(
                "DELETE FROM tb_tokens WHERE token IN ("
              + "SELECT t.token FROM tb_tokens t JOIN tb_clientes c "
              + "ON t.token LIKE c.id_cliente || '-%' WHERE c.usuario = ?)")) {
            st.setString(1, usuario);
            st.executeUpdate();
        }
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
