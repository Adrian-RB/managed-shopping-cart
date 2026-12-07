# Development signing

Registered DEV package: com.managedshoppingcart.app.dev.
Expected certificate SHA-1: 4D:0F:CF:4D:DE:CD:67:6B:D3:89:91:49:B1:BE:E4:77:F8:E1:53:27.
Expected certificate SHA-256: 42:FE:1F:91:C1:91:0D:FC:09:73:C7:1F:1B:22:CF:CF:20:C0:BF:67:D1:22:49:0A:E4:AE:F1:4F:2B:CD:95:55.
Owner reports the Android OAuth client is registered. Google Identity Services uses Android package/certificate identity; no client secret or spreadsheet ID in the repository.

Gradle reads DEV_KEYSTORE_PATH, DEV_KEYSTORE_PASSWORD, DEV_KEY_ALIAS, DEV_KEY_PASSWORD from the environment. A partial configuration or incorrect SHA-256 fails. Compile/test/lint need no secrets. Packaging without persistent signing fails rather than silently selecting the default debug key. Use a trusted exact-source build job to reconstruct the PKCS12 from DEV_KEYSTORE_BASE64 in a private temporary directory, set these environment variables only for signing, disable configuration caching, and remove temporary files afterward. Never use signing secrets in untrusted PR jobs or expose them in logs. Verify final APK package and certificate with apksigner before delivery. Signing workflow execution is not included in V1.

OptiPlex: use the existing protected host-mounted keystore and password; export the variables only for the authorized build process. No key or password should enter Git. Owner reports four repository secrets and a Dropbox encrypted backup exist; remote checksum and independent password recovery remain pending. Production signing deferred.
