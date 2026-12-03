package es.aria_on_the_planet.quasar.domain.model

/**
 * 今のネットワークで通信量をどれだけ気にするか。Android のガイドラインに合わせ、Wi-Fi かモバイルか (transport) ではなく
 * 従量制か (`NET_CAPABILITY_NOT_METERED`) で決める (従量制の Wi-Fi・定額のモバイル回線もある)。
 */
enum class NetworkCost {
    /** 従量制でない。 */
    Unmetered,

    /** 従量制 (データセーバーはオフか、このアプリが対象外)。データセーバーがオフでも通信量を抑えるのがガイドライン。 */
    Metered,

    /** 従量制で、データセーバーがこのアプリに効いている (データセーバーは従量制のネットワークにだけ効く)。 */
    DataSaver,
}
