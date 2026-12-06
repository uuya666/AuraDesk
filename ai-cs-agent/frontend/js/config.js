/**
 * 前端配置：一般不用改。
 *
 * 页面可能以三种方式打开，这里自动判断该往哪儿发请求：
 *   1. 后端直接托管 http://localhost:8082/     → 同源，API 前缀留空
 *   2. 双击 index.html（file://）              → 指向 LOCAL_BACKEND
 *   3. Live Server / npx serve（:5173 :5500）  → 指向 LOCAL_BACKEND
 *
 * 后端换了端口，只改下面的 LOCAL_BACKEND 一处。
 */
(function () {
    const LOCAL_BACKEND = 'http://localhost:8082';

    // 常见静态服务器端口：页面由它们托管时，接口要单独指向后端
    const STATIC_DEV_PORTS = ['5173', '5500', '3000', '8000'];

    function resolveBase() {
        if (location.protocol === 'file:') return LOCAL_BACKEND;
        if (STATIC_DEV_PORTS.indexOf(location.port) >= 0) return LOCAL_BACKEND;
        return '';   // 由后端托管，同源请求
    }

    window.APP_CONFIG = {
        API_BASE: resolveBase()
    };
})();
