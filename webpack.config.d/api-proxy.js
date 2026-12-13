config.devServer = config.devServer || {};
config.devServer.proxy = [
    {
        context: ["/api"],
        target: "http://127.0.0.1:8081",
        changeOrigin: true,
        cookieDomainRewrite: ""
    }
];
