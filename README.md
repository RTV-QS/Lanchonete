> ## Trabalho de Qualidade de Software — Grupo RTV
>
> Este fork é utilizado pelo grupo RTV (Rafaella Lenzi, Thiago Moutinho e
> Leonardo Vaz) na disciplina COS482. O foco deste repositório é a execução dos
> testes; o código de produção não foi alterado para a entrega. Os artefatos
> produzidos pelo grupo estão organizados abaixo e também indexados no
> [README do fork Adopet](https://github.com/RTV-QS/Adopet#readme), ponto central do trabalho.
>
> Artefatos que ficam neste repositório:
>
> | Funcionalidade | Responsável | Artefatos |
> | --- | --- | --- |
> | Carrinho e finalização do pedido | Rafaella Lenzi | [relatório de execução](docs/entrega1/testes-manuais/Carrinho/TestPlanExecutionReportCarrinho.pdf) · [métricas](docs/entrega1/testes-manuais/Carrinho/GeneralTestPlanReportCarrinho.pdf) · [plano](docs/entrega1/testes-manuais/Carrinho/TestPlanReportCarrinho.pdf) · [casos (XML)](docs/entrega1/testes-manuais/Carrinho/testlink-carrinho.xml) · [planilha CT-CR](docs/entrega1/testes-manuais/Carrinho/casos-teste-CT-CR.csv) |
> | Consulta do cardápio | Thiago Moutinho | [relatório de execução](docs/entrega1/testes-manuais/Cardapio/TestPlanExecutionReportCardapio.pdf) · [métricas](docs/entrega1/testes-manuais/Cardapio/GeneralTestPlanReportCardapio.pdf) · [plano](docs/entrega1/testes-manuais/Cardapio/TestPlanReportCardapio.pdf) · [casos (XML)](docs/entrega1/testes-manuais/Cardapio/testlink-cardapio.xml) · [planilha CT-CM](docs/entrega1/testes-manuais/Cardapio/casos-teste-CT-CM.csv) |
> | Cadastro e login do cliente | Leonardo Vaz | [relatório de execução](docs/entrega1/testes-manuais/CadastroLogin/TestPlanExecutionReportCadastroLogin.pdf) · [métricas](docs/entrega1/testes-manuais/CadastroLogin/GeneralTestPlanReportCadastroLogin.pdf) · [plano](docs/entrega1/testes-manuais/CadastroLogin/TestPlanReportCadastroLogin.pdf) · [casos (XML)](docs/entrega1/testes-manuais/CadastroLogin/testlink-cadastro-login.xml) · [planilha CT-AL](docs/entrega1/testes-manuais/CadastroLogin/casos-teste-CT-AL.csv) · [verificação de backend](docs/entrega1/testes-manuais/CadastroLogin/verificacao-backend-cadastro-login.md) |
>
> Na **Entrega 2** (testes de sistema com Selenium):
>
> | Funcionalidade | Responsável | Artefatos |
> | --- | --- | --- |
> | Carrinho e finalização do pedido | Rafaella Lenzi | [`CarrinhoE2E`](src/test/java/e2e/CarrinhoE2E.java) (CT-CR-01, 07, 08 e 19) · [screenshots](docs/entrega2/e2e/carrinho-screenshots) |
> | Cadastro e login do cliente | Leonardo Vaz | [`CadastroLoginE2E`](src/test/java/e2e/CadastroLoginE2E.java) (CT-AL-01, 02, 07, 13 e 17) · [screenshots](docs/entrega2/e2e/cadastro-login-screenshots) |
> | Consulta do cardápio | Thiago Moutinho | [`CardapioE2E`](src/test/java/e2e/CardapioE2E.java) (CT-CM-01 a 08, 11, 13 e 14) · [screenshots](docs/entrega2/e2e/cardapio-screenshots) |
>
> Os testes E2E ficam no profile `e2e` do Maven, porque precisam da aplicação no ar. No
> Codespaces, com a aplicação no ar (`docker-compose up --build -d`) e o Chrome instalado:
>
> ```bash
> wget https://dl.google.com/linux/direct/google-chrome-stable_current_amd64.deb
> sudo apt-get install -y ./google-chrome-stable_current_amd64.deb
> mvn verify -Pe2e
> ```
>
> Se a aplicação não estiver em `localhost` — por exemplo, nos contêineres dentro do WSL com o
> Maven rodando no Windows — `CadastroLoginE2E` e `CardapioE2E` aceitam o endereço por parâmetro:
>
> ```bash
> mvn verify -Pe2e -Dlanchonete.host=172.17.53.3
> ```
>
> Para a Entrega 2, o `Dockerfile` passou a empacotar com `-Dmaven.test.skip=true`: a imagem
> de build usa JDK 8 e não compila os testes, que usam Java 11 por causa do Selenium 4.
>
> [Defeitos reportados](https://github.com/RTV-QS/Lanchonete/issues) ·
> [TestLink e ambiente](testlink/) ·
> [Ambiente local no Windows](docker-compose.windows.yml)
>
> O texto abaixo é o README original do projeto.

---

# APS-04-Lanchonete-Online-em-Java

## Sobre
Com o objetivo de desenvolver a capacidade dos alunos e obter nota na disciplina APS (Atividades Práticas Supervisionadas), 
foi proposto um projeto de desenvolvimento de um sistema para uma lanchonete online, onde o administrador consiga controlar 
os pedidos da lanchonete e emitir relatórios. A lanchonete devera permitir o cadastro dos usuários, para que eles possam realizar seus pedidos, 
e o cadastro de produtos, que ficariam por parte do administrador. Após o cadastro,  cliente poderá utilizar os ingredientes cadastrados para 
criar seu lanche personalizado. O sistema deverá fazer o controle dos pedidos de forma que agrade os clientes, e controlar tambem o estoque de produtos.

## Tecnologias Utilizadas

O Sistema funciona com base em um Frontend Utilizando HTML 5, CSS3 e JavaScript, e um Backend baseado em Java Web utilizando-se do Servidor Glassfish 4 
e muito baseado no uso de Servlets para a Comunicação atraves de requisições. Além disso o Sistema utiliza das Bibliotecas gson-2.8.6 e json-20200518 
Para a manipulação de Arquivos JSON dentro do Código Java, e de um Banco de Dados PostgreSQL, do qual o Código base também se encontra no repositório.

## Alguns Screenshots

![alt text](https://i.ibb.co/BPn99jW/248f5162-df3a-4754-8ade-82b9784f94d8.jpg)
![alt text](https://i.ibb.co/GM3r7Dd/daf6e1f9-676e-4a27-9669-80036dc52cce.jpg)
![alt text](https://i.ibb.co/kXdFFq5/e378bda9-bcc8-4483-bb2f-f2143a79817e.jpg)
![alt text](https://i.ibb.co/z7kqx4x/a5a0e3f3-3605-4d3f-b2ba-f54c2ef76f18.jpg)
![alt text](https://i.ibb.co/C6kMZLW/c1bad7f9-c79a-4516-9d08-bc2548ee9880.jpg)
![alt text](https://i.ibb.co/2321674/8a74fb26-1db0-49df-b2d7-2479d0567a4e.jpg)
![alt text](https://i.ibb.co/2YSbvGZ/8d3386e3-d13b-4a42-b389-151fbadb1d77.jpg)

## Como rodar o projeto

### Pré-requisitos
- [Docker](https://www.docker.com/get-started) e [Docker Compose](https://docs.docker.com/compose/install/)
- [Java 8+](https://adoptopenjdk.net/) e [Maven](https://maven.apache.org/)

### Passos para executar

1. **Clone o repositório:**

   ```bash
   git clone <url-do-repositorio>
   cd APS-04-Lanchonete-Online-em-Java
   ```

2. **Suba os containers com Docker Compose:**

   ```bash
   docker-compose up --build -d
   ```

   Isso irá criar e iniciar os containers do banco de dados PostgreSQL e do servidor Tomcat com a aplicação.

3. **Acesse a aplicação:**

   - API: [http://localhost:8080](http://localhost:8080)

4. **Para parar e remover tudo:**

   ```bash
   docker-compose down -v
   ```

### Observações
- O banco de dados será inicializado automaticamente com as tabelas necessárias e o usuário de admin para login.
- Caso precise alterar configurações, edite os arquivos `docker-compose.yml` ou `banco.sql`.
- Se houver problemas de cache no navegador, utilize Ctrl+F5 ou limpe o cache manualmente.
