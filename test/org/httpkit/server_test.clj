(ns org.httpkit.server-test
  (:use clojure.test
        ring.middleware.file-info
        org.httpkit.test-util
        [clojure.java.io :only [input-stream]]
        [ring.adapter.jetty :only [run-jetty]]
        (compojure [core :only [defroutes GET POST ANY context]]
                   [handler :only [site]])
        org.httpkit.server
        org.httpkit.timer)
  (:require [clj-http.client :as http]
            [org.httpkit.ws-test :as ws]
            [org.httpkit.client :as client])
  (:import [java.io FileInputStream]
           org.httpkit.SpecialHttpClient
           [java.net InetSocketAddress]
           [java.nio.channels ServerSocketChannel]
           (java.nio.file Files)
           (java.util.concurrent CountDownLatch ThreadPoolExecutor TimeUnit ArrayBlockingQueue)))

(defn file-handler [req]
  {:status 200
   :body (let [l (to-int (or (-> req :params :l) "5024000"))]
           (gen-tempfile l ".txt"))})

(defn inputstream-handler [req]
  (let [l (-> req :params :l to-int)
        file (gen-tempfile l ".txt")]
    {:status 200
     :body (FileInputStream. file)}))

(defn bytearray-handler [req]
  (let [l (-> req :params :l to-int)
        file (gen-tempfile l ".txt")]
    {:status 200
     :body (Files/readAllBytes (.toPath file))}))

(defn many-headers-handler [req]
  (let [count (or (-> req :params :count to-int) 20)]
    {:status 200
     :headers (assoc
               (into {} (map (fn [idx]
                               [(str "key-" idx) (str "value-" idx)])
                             (range 0 (inc count))))
               "x-header-1" ["abc" "def"])}))

(defn multipart-handler [req]
  (let [{:keys [title file]} (:params req)]
    {:status 200
     :body (str title ": " (:size file))}))

(defn async-handler [req]
  (as-channel req {:on-open
                   #(send! % {:status 200 :body "hello async"})}))

(defn async-just-body [req]
  (as-channel req {:on-open
                   #(send! % "just-body")}))

(defn streaming-handler [req]
  (let [s (or (-> req :params :s) (subs const-string 0 1024))
        n (+ (rand-int 128) 10)
        seqs (partition n n '() s)]     ; padding with empty
    (as-channel req
                {:on-close (fn [channel status]
                             (close-handler status))
                 :on-open
                 (fn [channel]
                   (send! channel (first seqs) false)
                   (doseq [p (rest seqs)]
                     ;; should only pick the body if a map
                     (send! channel (if (rand-nth [true false])
                                 p
                                 {:body p})
                            false)) ;; do not close
                   (send! channel "" true))} ;; same as (close channel)
                )))

(defn slow-server-handler [req]
  (as-channel req
              {:on-close
               (fn [channel status]
                 (close-handler status))
               :on-open (fn [channel]
                          (send! channel "hello world")
                          (schedule-task 10     ; 10ms
                                         (send! channel "hello world 2"))
                          (schedule-task 20
                                         (send! channel "finish")
                                         (close channel)))}))

(defn async-with-timeout [req]
  (let [time (to-int (-> req :params :time))
        cancel (-> req :params :cancel)]
    (as-channel req
                {:on-open (fn [channel]
                            (with-timeout send! time
                              (send! channel {:status 200
                                              :body (str time "ms")})
                              (when cancel
                                (send! channel {:status 200 ; should return ok
                                                :body "canceled"}))))})))

(defn streaming-demo [request]
  (let [time (Integer/valueOf (or ^String (-> request :params :i) 200))]
    (as-channel request
                {:on-close (fn [channel status]
                             (println channel "closed" status))
                 :on-open (fn [channel]
                            (let [id (atom 0)]
                              ((fn sent-messge []
                                 (send! channel (str "message from server #" (swap! id inc)))
                                 (when (open? channel)
                                   (schedule-task time (sent-messge)))))))})))

(defroutes test-routes
  (GET "/" [] "hello world")
  (GET "/timeout" [] async-with-timeout)
  (GET "/headers" [] many-headers-handler)
  (ANY "/spec" [] (fn [req] (pr-str (dissoc req :body :async-channel))))
  (GET "/string" [] (fn [req] {:status 200
                               :headers {:content-type "text/plain"} ; Keyword, Ref. #343
                               :body "Hello World"}))
  (GET "/iseq" [] (fn [req] {:status 200
                             :headers {"Content-Type" "text/plain"}
                             :body (range 1 10)}))
  (GET "/iseq-empty" [] (fn [req] {:status 200
                                   :headers {"Content-Type" "text/plain"}
                                   :body '()}))
  (GET "/file" [] (wrap-file-info file-handler))
  (GET "/ws" [] (fn [req]
                  (as-channel req
                              {:on-receive (fn [channel mesg]
                                             (send! channel mesg))})))
  (context "/ws2" [] ws/test-routes)
  (GET "/inputstream" [] inputstream-handler)
  (GET "/bytearray" [] bytearray-handler)
  (POST "/multipart" [] multipart-handler)
  (POST "/chunked-input" [] (fn [req] {:status 200
                                       :body (str (:content-length req))}))
  (GET "/length" [] (fn [req]
                      (let [l (-> req :params :length to-int)]
                        {:status 200
                         ;; this is wrong, but server should correct it
                         :headers {"content-length" 10000}
                         :body (subs const-string 0 l)})))
  (GET "/null" [] (fn [req] {:status 200 :body nil}))
  (GET "/demo" [] streaming-demo)

  (GET "/async" [] async-handler)
  (GET "/slow" [] slow-server-handler)
  (GET "/streaming" [] streaming-handler)
  (GET "/async-just-body" [] async-just-body)
  (GET "/streaming-empty-first" []
    (fn [req]
      (as-channel req
        {:on-open (fn [ch] (send! ch "" false) (send! ch "hello"))})))
  (GET "/i-set-date" [] (fn [req] {:status 200
                                   :headers {"Date" "Tue, 7 Mar 2017 19:52:50 GMT"}
                                   :body ""}))
  (ANY "*" [] (fn [req] (pr-str (dissoc req :async-channel)))))

(use-fixtures :once (fn [f]
                      (let [server (run-server
                                    (site test-routes) {:port 4347})]
                        (try (f) (finally (server))))))

(deftest test-ring-spec
  (let [req (-> (http/get "http://localhost:4347/spec?c=d"
                          {:query-params {"a" "b"}})
                :body read-string)]
    (is (= 4347 (:server-port req)))
    (is (= "127.0.0.1" (:remote-addr req)))
    (is (= "localhost" (:server-name req)))
    (is (= "HTTP/1.1" (:protocol req)))
    (is (= "/spec" (:uri req)))
    (is (= "c=d&a=b" (:query-string req)))
    (is (= :http (:scheme req)))
    (is (= :get (:request-method  req)))
    (is (= "utf8" (:character-encoding req)))
    (is (= nil (:content-type req))))
  (let [req (-> (http/post "http://localhost:4347/spec?a=b"
                           {:headers {"content-typE"
                                      "application/x-www-form-urlencoded"}
                            :body "p=c&d=e"})
                :body read-string)]
    (is (= 4347 (:server-port req)))
    (is (= "127.0.0.1" (:remote-addr req)))
    (is (= "localhost" (:server-name req)))
    (is (= "/spec" (:uri req)))
    (is (= "a=b" (:query-string req)))
    (is (= "c" (-> req :params :p)))
    (is (= :http (:scheme req)))
    (is (= :post (:request-method  req)))
    (is (= "application/x-www-form-urlencoded" (:content-type req)))
    (is (= "utf8" (:character-encoding req))))
  (let [req (-> (http/get "http://localhost:4347/spec"
                  {:headers {"content-type" "application/example; version=1"}})
                :body read-string)]
    (is (= "application/example; version=1" (:content-type req)))
    (is (= "utf8" (:character-encoding req))))
  (let [req (-> (http/get "http://localhost:4347/spec"
                  {:headers {"content-type"
                             "text/plain; version=1; Charset=\"UTF-8\""}})
                :body read-string)]
    (is (= "text/plain" (:content-type req)))
    (is (= "UTF-8" (:character-encoding req)))))

(deftest test-legacy-unsafe-remote-addr-option
  (let [req {:headers {"X-Forwarded-For" "1.2.3.4"}
             :as      :text}
       handler (fn [req] {:status 200 :body (:remote-addr req)}) ]
    (testing "legacy-unsafe-remote-addr? true allows spoofing"
      (let [server  (run-server handler {:port 3474})]
        (try
          (let [resp @(client/get "http://localhost:3474" req)]
            (is (= "1.2.3.4" (:body resp))))
          (finally (server)))) )
    (testing "legacy-unsafe-remote-addr? false does not allow spoofing"
      (let [server  (run-server handler {:port 3474 :legacy-unsafe-remote-addr? false})]
        (try
          (let [resp @(client/get "http://localhost:3474" req)]
            (is (= "127.0.0.1" (:body resp))))
          (finally (server)))))))

(deftest test-duplicate-request-headers ; Ref. #615
  (let [request (promise)
        handler (fn [req] (deliver request req) {:status 200})
        server  (run-server handler {:port 0})
        port    (:local-port (meta server))]
    (try
      @(client/get (str "http://localhost:" port)
         {:headers {"x-dup" ["a" "b"] "Cookie" ["c1=1" "c2=2"]}})
      (is (= {"x-dup" "a,b" "cookie" "c1=1;c2=2"}
             (select-keys (:headers @request) ["x-dup" "cookie"])))
      (finally (server)))))

(deftest test-body-string
  (let [resp (http/get "http://localhost:4347/string")]
    (is (= (:status resp) 200))
    (is (= (get-in resp [:headers "content-type"]) "text/plain"))
    (is (= (:body resp) "Hello World"))))

(deftest test-many-headers
  (doseq [c (range 5 40)]
    (let [resp (http/get (str "http://localhost:4347/headers?count=" c))]
      (is (= (:status resp) 200))
      (is (= (get-in resp [:headers (str "key-" c)]) (str "value-" c))))))

(deftest test-body-file
  (doseq [length (range 1 (* 1024 1024 8) 1439987)]
    (let [resp (http/get (str "http://localhost:4347/file?l=" length))]
      (is (= (:status resp) 200))
      (is (= (get-in resp [:headers "content-type"]) "text/plain"))
      (is (= length (count (:body resp)))))))

(deftest test-other-body-file
  (let [resp (http/get "http://localhost:4347/file")]
    (is (= (:status resp) 200))
    (is (= (get-in resp [:headers "content-type"]) "text/plain"))
    (is (:body resp))))

(deftest test-body-inputstream
  (doseq [length (range 1 (* 1024 1024 5) 1439987)] ; max 5m, many files
    (let [uri (str "http://localhost:4347/inputstream?l=" length)
          resp (http/get uri)]
      (is (= (:status resp) 200))
      (is (= length (count (:body resp)))))))

(deftest test-body-bytearray
  (doseq [length (range 1 (* 1024 1024 5) 1439987)] ; max 5m, many files
    (let [uri (str "http://localhost:4347/bytearray?l=" length)
          resp (http/get uri)]
      (is (= (:status resp) 200))
      (is (= length (count (:body resp)))))))

;; https://github.com/http-kit/http-kit/issues/127
(deftest test-wrong-content-length
  (doseq [length (range 1 1000 333)] ; max 5m, many files
    (let [uri (str "http://localhost:4347/length?length=" length)
          resp (http/get uri)]
      (is (= (:status resp) 200))
      (is (= length (count (:body resp)))))))

(deftest test-respect-user-content-length
  (testing "Legacy behavior - should override user Content-Length"
    (let [test-port 4348
          legacy-handler (fn [req]
                           {:status 200
                            :headers {"Content-Length" "1234"}
                            :body nil})
          server (run-server legacy-handler {:port test-port
                                             :legacy-return-value? false
                                             :legacy-content-length? true})]
      (try
        (is (= (get-in (http/head (str "http://localhost:" test-port)) [:headers "content-length"])
               "0"))
        (finally
          (server-stop! server)))))

  (testing "New behavior - should respect user Content-Length for HEAD requests"
    (let [test-port 4349
          new-handler (fn [req]
                        {:status 200
                         :headers {"Content-Length" "1234"}
                         :body nil})
          server (run-server new-handler {:port test-port
                                          :legacy-return-value? false
                                          :legacy-content-length? false})]
      (try
        (is (= (get-in (http/head (str "http://localhost:" test-port)) [:headers "content-length"])
               "1234"))
        (finally
          (server-stop! server)))))

  (testing "New behavior also applies to asynchronous HEAD responses"
    (let [test-port 4349
          async-handler
          (fn [req]
            (as-channel req
              {:on-open
               #(send! % {:status 200
                          :headers {"Content-Length" "1234"}
                          :body nil})}))
          server (run-server async-handler {:port test-port
                                            :legacy-return-value? false
                                            :legacy-content-length? false})]
      (try
        (is (= (get-in (http/head (str "http://localhost:" test-port))
                       [:headers "content-length"])
               "1234"))
        (finally
          (server-stop! server)))))

  (testing "Body-bearing responses use their actual Content-Length"
    (let [test-port 4350
          mismatch-handler (fn [req]
                             {:status 200
                              ;; body is 5 chars, but Content-Length says 5678
                              :headers {"content-length" "5678"}
                              :body "hello"})
          server (run-server mismatch-handler {:port test-port
                                               :legacy-return-value? false
                                               :legacy-content-length? false})]
      (try
        (let [response (http/get (str "http://localhost:" test-port))]
          (is (= "5" (get-in response [:headers "content-length"])))
          (is (= "hello" (:body response))))
        (finally
          (server-stop! server)))))

  (testing "New behavior falls back to auto-calculation when no Content-Length provided"
    (let [test-port 4351
          handler-no-cl (fn [req]
                          {:status 200
                           :headers {"Content-Type" "text/plain"}
                           :body "hello world"})
          server (run-server handler-no-cl {:port test-port
                                            :legacy-return-value? false
                                            :legacy-content-length? false})]
      (try
        (is (= (get-in (http/get (str "http://localhost:" test-port)) [:headers "content-length"])
               "11"))
        (finally
          (server-stop! server))))))

(deftest test-body-iseq
  (let [resp (http/get "http://localhost:4347/iseq")]
    (is (= (:status resp) 200))
    (is (= (get-in resp [:headers "content-type"]) "text/plain"))
    (is (= (:body resp) (apply str (range 1 10))))))

(deftest test-body-null
  (let [resp (http/get "http://localhost:4347/null")]
    (is (= (:status resp) 200))
    (is (= "" (:body resp)))))

(deftest ipv6-host-header
  (let [resp (http/get "http://localhost:4347/"
                       {:headers {"host" "[::ffff:a9fe:a9fe]"}})]
    (is (= 200 (:status resp)))))

(deftest ipv6-host-header-with-port
  (let [resp (http/get "http://localhost:4347/"
                       {:headers {"host" "[::ffff:a9fe:a9fe]:80"}})]
    (is (= 200 (:status resp)))))

(deftest rejects-blank-host-header
  (let [resp (http/get "http://localhost:4347/"
                       {:headers {"host" ""} :throw-exceptions false})]
    (is (= 400 (:status resp)))))

(deftest test-host-header-port-validity
  (is (= 200 (:status (http/get "http://localhost:4347/" {:headers {"host" "localhost"}}))))
  (is (= 200 (:status (http/get "http://localhost:4347/" {:headers {"host" "localhost:4347"}}))))
  (is (= 200 (:status (http/get "http://localhost:4347/" {:headers {"host" "localhost:"}}))))
  (is (= 400 (:status (http/get "http://localhost:4347/" {:headers {"host" "localhost:es"} :throw-exceptions false})) ))
  (is (= 400 (:status (http/get "http://localhost:4347/" {:headers {"host" "localhost:()"} :throw-exceptions false})))))

;;;;; async

(deftest test-timer
  (let [resp (http/get "http://localhost:4347/timeout?time=100&cancel=true")]
    (is (= (:status resp) 200))
    (is (= (:body resp) "canceled")))
  (let [resp (http/get "http://localhost:4347/timeout?time=100")]
    (is (= (:status resp) 200))
    (is (= (:body resp) "100ms"))))

(deftest test-async
  (let [resp (http/get "http://localhost:4347/async")]
    (is (= (:status resp) 200))
    (is (= (:body resp) "hello async"))))

(deftest test-async-just-body
  (let [resp (http/get "http://localhost:4347/async-just-body")]
    (is (= (:status resp) 200))
    (is (:headers resp))
    (is (= (:body resp) "just-body"))))

(deftest test-streaming-body
  (doseq [_ (range 1 2)]
    (let [s (subs const-string 0 (+ (rand-int 1024) 256))
          resp @(client/get (str "http://localhost:4347/streaming?s=" s))]
      (is (= (:status resp) 200))
      (is (:headers resp))
      (is (= (:body resp) s))
      (check-on-close-called)))
  (doseq [_ (range 1 2)]
    (let [s (subs const-string 0 (+ (rand-int 1024) 256))
          resp @(client/get (str "http://localhost:4347/streaming?s=" s)
                            {:headers {"Connection" "close"}})]
      (is (= (:status resp) 200))
      (is (:headers resp))
      (is (= (:body resp) s))
      (check-on-close-called))))

(deftest test-streaming-empty-first-send
  (is (= "hello" (:body @(client/get "http://localhost:4347/streaming-empty-first")))))

(deftest test-client-abort-server-receive-on-close
  (doseq [i (range 0 2)]
    (SpecialHttpClient/getPartial "http://localhost:4347/slow")
    (check-on-close-called))
  (let [resp @(client/get (str "http://localhost:4347/slow"))] ; blocking wait
    (is (= 200 (:status resp)))))

(deftest test-multipart
  (let [title "This is a pic"
        size 102400
        resp (http/post "http://localhost:4347/multipart"
                        {:multipart [{:name "title" :content title}
                                     {:name "file" :content (gen-tempfile size ".jpg")}]})]
    (is (= (:status resp) 200))
    (is (= (str title ": " size) (:body resp)))))

(deftest test-uri-len
  (doseq [_ (range 0 50)]
    (let [path (str "/abc" (subs const-string 0 (rand-int 8000)))
          resp @(client/get (str "http://localhost:4347" path))]
      (is (= 200 (:status resp)))
      (is (= path (-> resp :body read-string :uri)))))
  (doseq [_ (range 0 20)]
    (let [path (str "/abc" (subs const-string 0 (+ (rand-int 4000) 8192)))
          resp @(client/get (str "http://localhost:4347" path))]
      (is (= 414 (:status resp)))))
  (is (= 431 (:status @(client/get "http://localhost:4347/"
                         {:headers {"cookie" (subs const-string 0 9000)}})))
    "Header line too long"))

(deftest test-client-sent-one-byte-a-time
  (doseq [_ (range 0 4)]
    (let [resp (SpecialHttpClient/slowGet "http://localhost:4347/")]
      (is (re-find #"200" resp))
      (is (re-find #"hello world" resp)))))

(deftest test-decoding-100cpu           ; regression
  ;; request + request sent to server, wait for 2 server responses
  (let [resp (SpecialHttpClient/get2 "http://localhost:4347/")]
    (is (= 2 (count (re-seq #"hello world" resp))))
    (is (= 2 (count (re-seq #"200" resp))))))

(deftest test-http10-keepalive
  ;; request + request sent to server, wait for 2 server responses
  (let [resp (SpecialHttpClient/http10 "http://localhost:4347/")]
    (is (re-find #"200" resp))
    (is (re-find #"Keep-Alive" resp))))

(deftest ^:skip-ci test-ipv6
  ;; GitHub Actions has difficulties with [::1] IPv6 on AWS CIs,
  ;; Ref. <https://github.com/actions/runner-images/issues/668>
  ;; TODO add more
  (is (= "hello world" (:body (http/get "http://[::1]:4347/")))))

(deftest test-chunked-encoding
  (let [size 4194304
        resp (http/post "http://localhost:4347/chunked-input"
                        ;; no :length, HttpClient will split body as 2k chunk
                        ;; server need to decode the chunked encoding
                        {:body (input-stream (gen-tempfile size ".jpg"))})]
    (is (= 200 (:status resp)))
    (is (= (str size) (:body resp)))))

;;; start a test server, for test or benchmark
(defonce tmp-server (atom nil))

(defn -main [& args]
  (when-let [server @tmp-server]
    (server))
  ;; start a jetty server with https for https client test
  (run-jetty (site test-routes) {:port 14347
                                 :join? false
                                 :ssl-port 9898
                                 :ssl? true
                                 :key-password "123456"
                                 :keystore "test/ssl_keystore"})
  (reset! tmp-server (run-server (site test-routes) {:port 9090}))
  (println "server started at 0.0.0.0:9090"))

;;; Test graceful stopping
(defn- slow-request-handler [sleep-time]
  (fn [request]
    (try
      (Thread/sleep sleep-time) {:body "ok"}
      (catch Exception e
        {:status 500}))))

(deftest test-get-local-port
  (let [server (run-server (site test-routes) {:port 0})]
    (is (> (:local-port (meta server)) 0))
    (server)))

(deftest test-application-gets-to-set-date
  (let [server (run-server (site test-routes) {:port 9090})]
    (is (= "Tue, 7 Mar 2017 19:52:50 GMT"
           (-> (http/get "http://localhost:9090/i-set-date")
               :headers
               (get "Date"))))
    (server)))

(deftest test-immediate-stop-kills-inflight-requests
  (let [server (run-server (slow-request-handler 2000) {:port 3474})
        resp (future (try (http/get "http://localhost:3474")
                          (catch Exception e {:status "fail"})))]
    (Thread/sleep 100)
    (server)
    (is (= "fail" (:status @resp)))))

(deftest test-graceful-stop-kills-long-inflight-requests
  (let [server (run-server (slow-request-handler 2000) {:port 3474})
        resp (future (try (http/get "http://localhost:3474")
                          (catch Exception e {:status "fail"})))]
    (Thread/sleep 100)
    (server :timeout 100)
    (is (= "fail" (:status @resp)))))

(deftest test-graceful-stop-responds-to-inflight-requests
  (let [server (run-server (slow-request-handler 500) {:port 3474})
        resp (future (try (http/get "http://localhost:3474")
                          (catch Exception e {:status "fail"})))]
    (Thread/sleep 100)
    (server :timeout 3000)
    (is (= 200 (:status @resp)))))

(deftest test-use-external-thread-pool
  (let [test-pool (ThreadPoolExecutor. 1, 1, 0, TimeUnit/MILLISECONDS, (ArrayBlockingQueue. 1))
        server (run-server (site test-routes) {:worker-pool test-pool
                                               :port 3474})
        resp (future (try (http/get "http://localhost:3474/")
                          (catch Exception e {:status "fail"})))]
    (Thread/sleep 100)
    (server)
    (is (= "hello world" (:body @resp)))
    (is (= 200 (:status @resp)))))

(deftest test-server-status
  (let [entered_ (promise)
        release_ (promise)
        server   (run-server (fn [_] (deliver entered_ true) (deref release_ 5000 nil) {:body "ok"})
                   {:port 3474 :legacy-return-value? false})
        resp_    (future (try (http/get "http://localhost:3474") (catch Exception e {:status "fail"})))]

    (is (deref entered_ 5000 false) "Request in flight")
    (is (= (server-status server) :running))
    (let [f_ (future (server-stop! server {:timeout 5000}))]
      (loop [n 0] ; Await stop call start (it then blocks on held request)
        (when (and (= (server-status server) :running) (< n 500))
          (Thread/sleep 10)
          (recur (inc n))))
      (is (= (server-status server) :stopping))
      (deliver release_ true)
      (is (= (deref @f_ 5000 false) true)))

    (is (= (server-status server) :stopped))
    (is (= (:status @resp_) 200))))

(deftest test-server-header
  (let [url #(format "http://localhost:%s/headers?count=1" %)
        get-server-header #(get-in (into {} %) [:headers "Server"])]

    ;; Default header
    (let [server (run-server (site test-routes) {:port 3476})
          resp   (http/get (url 3476))]
      (is (= (:status resp) 200))
      (is (= "http-kit" (get-server-header resp)))
      (server))

    ;; Custom header
    (let [server (run-server (site test-routes) {:port 3477 :server-header "my-server"})
          resp   (http/get (url 3477))]
      (is (= (:status resp) 200))
      (is (= "my-server" (get-server-header resp)))
      (server))

    ;; No header
    (let [server (run-server (site test-routes) {:port 3475 :server-header nil})
          resp   (http/get (url 3475))]
      (is (= (:status resp) 200))
      (is (nil? (get-server-header resp)))
      (server))))

(deftest test-channel-reuse-async ; Ref. #375
  ;; lein test :only org.httpkit.server-test/test-channel-reuse-async
  ;; For this test, we want all client reqs to use the same socket
  (http/with-async-connection-pool {:threads 1}
    (let [ch_        (atom nil)
          responses_ (atom {}) ; {<n> <resp>}

          captured_ (atom []) ; [<send-success?> ...]
          capture!  (fn [result] (swap! captured_ conj result) result)

          resp-200  (fn [body] {:status 200, :headers {"Content-Type" "text/plain"}, :body body})
          server
          (run-server
           (fn [req]
             (case (:uri req)
               "/0"
               (as-channel req
                           {:on-open
                            (fn [ch]
                              (let [resp (resp-200 "0")]
                                (reset! ch_ ch) ; Hold channel!
                                (capture! (send! ch resp)) ; Will close @ch_
                                (capture! (send! ch resp))))})

               "/1"
               (as-channel req {:on-open
                                (fn [ch]
                                  (let [resp (resp-200 "1")]
                                    (capture! (send! @ch_ resp)) ; Try re-use @ch_
                                    (send!  ch  resp)))})

               "/2" ; Fully sync response, without `as-channel`
               (let [resp (resp-200 "2")]
                 (capture! (send! @ch_ resp)) ; Try re-use @ch_
                 resp)))

           {:port 3474})]

      (reset! tmp-server server) ; For convenience during REPL/testing

      (dotimes [n 3]
        ;; Requests to: /0, /1, /2
        (http/get (str "http://localhost:3474/" n)
                  {:async? true}
                  (fn cb [resp] (swap! responses_ #(assoc % n resp)))
                  (fn cb [ex]   (swap! responses_ #(assoc % n   ex))))
        (Thread/sleep 50))

      (Thread/sleep 100)
      (server)

      ;; After the first `send!`, @ch_ should *stay* closed,
      ;; and further attempts to `send!` to @ch_ should fail.
      (is (= [true false false false] @captured_))

      ;; Each req to uri /N should return body "N"
      (is (= "0" (:body (get @responses_ 0))))
      (is (= "1" (:body (get @responses_ 1))))
      (is (= "2" (:body (get @responses_ 2)))))))

(deftest test-pipelined-requests-await-response-drain ; Ref. #619
  (let [n-reqs   100
        n-calls_ (atom 0)
        padding  (apply str (repeat (* 256 1024) "x"))
        server   (run-server
                   (fn [_] {:body (str (format "%05d" (swap! n-calls_ inc)) padding)})
                   {:port 3474})]
    (try
      (with-open [socket (doto (java.net.Socket. "localhost" 3474) (.setSoTimeout 10000))]
        (.write (.getOutputStream socket)
          (.getBytes
            (str (apply str (repeat (dec n-reqs) "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n"))
              "GET / HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")))

        (Thread/sleep 500)
        (is (< 0 @n-calls_ n-reqs) "Client isn't reading, so later requests aren't yet handled")

        (is (= (map #(format "%05d" %) (range 1 (inc n-reqs)))
               (map second (re-seq #"\r\n\r\n(\d{5})" (slurp (.getInputStream socket) :encoding "ISO-8859-1"))))
          "All responses arrive in order once client reads"))
      (finally (server)))))

(deftest test-queued-bytes ; Ref. #619
  (let [ch_    (promise)
        server (run-server (fn [req] (as-channel req {:on-open #(deliver ch_ %)})) {:port 3474})]
    (try
      (with-open [socket (java.net.Socket. "localhost" 3474)]
        (.write (.getOutputStream socket) (.getBytes "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n"))
        (let [ch    (deref ch_ 5000 nil)
              chunk (apply str (repeat (* 64 1024) "x"))]

          (is (= 0 (queued-bytes ch)))
          (dotimes [_ 400] (send! ch chunk false))
          (is (pos? (queued-bytes ch)) "Client isn't reading, so sends queue")

          (future ; Client starts reading
            (let [in (.getInputStream socket), buf (byte-array 65536)]
              (while (pos? (.read in buf)))))
          (loop [n 0] ; Await client catching up
            (when (and (pos? (queued-bytes ch)) (< n 500))
              (Thread/sleep 10)
              (recur (inc n))))
          (is (= 0 (queued-bytes ch)) "Client has read everything")))
      (finally (server)))))

(deftest test-lazy-seq-body-streams ; Ref. #595
  (let [event-2  (promise)
        server   (run-server
                   (fn [req]
                     {:status  200
                      :headers {"Content-Type" "text/event-stream"}
                      :body    (case (:uri req)
                                 "/sse"   (cons "data: 1\n\n" (lazy-seq [@event-2]))
                                 "/throw" (cons "data: 1\n\n" (lazy-seq (throw (Exception. "boom"))))
                                 "/empty" (lazy-seq nil))})
                   {:port 3474})
        read-until ; Read from socket until s seen, or EOF
        (fn [in s]
          (loop [acc ""]
            (if (.contains ^String acc ^String s)
              acc
              (let [b (.read ^java.io.InputStream in)]
                (if (neg? b) acc (recur (str acc (char b))))))))]
    (try
      (testing "First element is sent while next is pending, and connection is kept alive"
        (with-open [socket (doto (java.net.Socket. "localhost" 3474) (.setSoTimeout 5000))]
          (let [in (.getInputStream socket), out (.getOutputStream socket)]
            (.write out (.getBytes "GET /sse HTTP/1.1\r\nHost: localhost\r\n\r\n"))
            (let [head (read-until in "data: 1")]
              (is (.contains ^String head "data: 1") "Event 1 arrives before event 2 is produced")
              (is (.contains ^String head "Transfer-Encoding: chunked")))
            (deliver event-2 "data: 2\n\n")
            (is (.contains ^String (read-until in "\r\n0\r\n\r\n") "data: 2"))

            (.write out (.getBytes "GET /empty HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"))
            (is (re-find #"(?i)content-length: 0\r\n" (slurp in))))))

      (testing "HTTP/1.0 response is close-delimited"
        (with-open [socket (doto (java.net.Socket. "localhost" 3474) (.setSoTimeout 5000))]
          (.write (.getOutputStream socket) (.getBytes "GET /sse HTTP/1.0\r\n\r\n"))
          (let [resp (slurp (.getInputStream socket))]
            (is (.endsWith ^String resp "\r\n\r\ndata: 1\n\ndata: 2\n\n"))
            (is (not (.contains ^String resp "chunked"))))))

      (testing "Error mid-seq closes connection without final chunk"
        (with-open [socket (doto (java.net.Socket. "localhost" 3474) (.setSoTimeout 5000))]
          (.write (.getOutputStream socket) (.getBytes "GET /throw HTTP/1.1\r\nHost: localhost\r\n\r\n"))
          (let [resp (slurp (.getInputStream socket))]
            (is (.contains ^String resp "data: 1"))
            (is (not (.contains ^String resp "\r\n0\r\n\r\n"))))))
      (finally (server)))))

(defroutes custom-routes
  (GET "/" [] "hello world"))

(deftest custom-providers
  (testing "can use a server based on custom address and channel providers"

    (let [calls (atom [])
          server (run-server
                  custom-routes
                  {:address-finder (fn []
                                     (swap! calls conj :address)
                                     (InetSocketAddress. "0.0.0.0" 34749))
                   :channel-factory (fn [_]
                                      (swap! calls conj :channel)
                                      (ServerSocketChannel/open))} )]
      (try
        (is (= "hello world" (:body (http/get "http://localhost:34749"))))
        (is (= [:address :channel] @calls))
        (finally (server))))))

(defn- ring-async-handler [{:keys [uri]} respond raise]
  (case uri
    "/world" (respond {:status 200, :headers {}, :body "hello world"})
    "/head"  (respond {:status 200, :headers {"X-Foo" "bar"}, :body ""})
    "/slow"  (future (Thread/sleep 1000)
                     (respond {:status 200, :headers {}, :body "hello world"}))
    "/error" (raise (ex-info "error" {}))))

(deftest test-ring-async-handlers
  (let [server (run-server ring-async-handler {:port 9091, :ring-async? true})]
    (try
      (is (= "hello world" (:body (http/get "http://localhost:9091/world"))))
      (is (= "bar" (get-in (http/get "http://localhost:9091/head") [:headers "x-foo"])))
      (is (= "hello world" (:body (http/get "http://localhost:9091/slow"))))
      (is (= 500 (:status (http/get "http://localhost:9091/error"
                                    {:throw-exceptions false}))))
      (finally (server)))))

(deftest can-join-server
  (let [before-latch (CountDownLatch. 1)
        after-latch  (CountDownLatch. 1)
        state_       (atom nil)
        server
        (run-server
          identity ; Handler irrelevant, we don't send any requests
          {:legacy-return-value? false
           :port 10871})

        joiner
        (fn []
          (reset! state_ :before-join)
          (.countDown before-latch)

          (server-join server) ; Blocks

          (reset! state_ :after-join)
          (.countDown after-latch))]

    (.start (Thread. joiner))

    (.await before-latch)
    (is (= @state_ :before-join))

    (server-stop! server)

    (.await after-latch)
    (is (= @state_ :after-join))))
