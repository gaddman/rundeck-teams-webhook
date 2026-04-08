import com.dtolabs.rundeck.plugins.notification.NotificationPlugin
import groovy.json.JsonOutput

/**
 * Microsoft Teams Webhook Notification Plugin for Rundeck.
 *
 * Uses Adaptive Cards payload format for compatibility with the latest
 * Teams Workflows / Power Automate incoming webhooks.
 * Native Groovy/Java HTTP with proxy support.
 *
 * Proxy is read from Java system properties:
 *   https.proxyHost / https.proxyPort
 *   http.proxyHost  / http.proxyPort
 */
rundeckPlugin(NotificationPlugin) {
  title = "Microsoft Teams webhook"
  description = "Notify to Microsoft Teams channel via webhook URL."

  configuration {
    webhook_url title: "Webhook URL", required: true, type: "String", description: "Teams incoming webhook URL. Create via Manage Channel → Connectors or via a Workflows 'When a Teams webhook request is received' trigger."
  }

  /**
   * Post JSON payload to the configured Microsoft Teams webhook URL.
   */
  def postToWebhook = { String jsonPayload, String webhookUrl ->
    String proxyHost = System.getProperty("https.proxyHost") ?: System.getProperty("http.proxyHost")
    String proxyPort = System.getProperty("https.proxyPort") ?: System.getProperty("http.proxyPort")

    def url = new URL(webhookUrl)
    def connection

    if (proxyHost && proxyPort) {
      def proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxyHost, proxyPort as int))
      connection = url.openConnection(proxy)
    } else {
      connection = url.openConnection()
    }

    connection.setRequestMethod("POST")
    connection.setRequestProperty("Content-Type", "application/json")
    connection.setDoOutput(true)
    connection.setConnectTimeout(15000)
    connection.setReadTimeout(15000)

    connection.getOutputStream().withWriter("UTF-8") { writer ->
      writer.write(jsonPayload)
    }

    def responseCode = connection.getResponseCode()
    if (responseCode >= 200 && responseCode < 300) {
      return true
    } else {
      def errorBody = connection.getErrorStream()?.text ?: "No error body"
      System.err.println("Teams webhook POST failed: HTTP ${responseCode} - ${errorBody}")
      return false
    }
  }

  /**
   * Build an Adaptive Card payload for the Teams Workflows webhook.
   * Uses the modern "message with attachments" envelope required by
   * Power Automate / Workflows-based incoming webhooks.
   */
  def buildAdaptiveCard = { String type, Map exec, boolean includeEndTime ->
    def facts = [
      [title: "Project",    value: exec.project ?: ""],
      [title: "Job Group",  value: exec.job.group ?: ""],
      [title: "Job Name",   value: exec.job.name ?: ""],
      [title: "Execution",  value: "#${exec.id}"],
      [title: "Started by", value: exec.user ?: ""],
      [title: "Status",     value: exec.status ?: ""],
      [title: "Started",    value: "${exec.dateStarted}"]
    ]
    if (includeEndTime) {
      facts << [title: "Ended", value: "${exec.dateEnded}"]
    }

    def factSetItems = facts.collect { f ->
      [type: "TextBlock", text: "**${f.title}:** ${f.value}", wrap: true, spacing: "Small"]
    }

    def bodyItems = [
      [
        type: "ColumnSet",
        columns: [
          [
            type: "Column",
            width: "auto",
            items: [
              [
                type: "TextBlock",
                text: " ",
                wrap: true
              ]
            ],
            style: type == "FAILURE" ? "attention" : type == "SUCCESS" ? "good" : "accent",
            width: "20px"
          ],
          [
            type: "Column",
            width: "stretch",
            items: [
              [
                type: "TextBlock",
                text: "[${type}] ${exec.project}/${exec.job.group}/${exec.job.name}",
                weight: "Bolder",
                size: "Medium",
                wrap: true
              ],
              [
                type: "TextBlock",
                text: exec.job.description ?: "",
                isSubtle: true,
                wrap: true,
                spacing: "Small"
              ]
            ] + factSetItems
          ]
        ]
      ]
    ]

    def card = [
      type: "message",
      attachments: [
        [
          contentType: "application/vnd.microsoft.card.adaptive",
          contentUrl: null,
          content: [
            "\$schema": "http://adaptivecards.io/schemas/adaptive-card.json",
            type: "AdaptiveCard",
            version: "1.4",
            body: bodyItems,
            actions: [
              [
                type: "Action.OpenUrl",
                title: "View job execution",
                url: "${exec.href}"
              ]
            ]
          ]
        ]
      ]
    ]

    return JsonOutput.toJson(card)
  }

  onstart {
    def json_payload = buildAdaptiveCard("START", execution, false)
    return postToWebhook(json_payload, configuration.webhook_url)
  }

  onfailure {
    def json_payload = buildAdaptiveCard("FAILURE", execution, true)
    return postToWebhook(json_payload, configuration.webhook_url)
  }

  onsuccess {
    def json_payload = buildAdaptiveCard("SUCCESS", execution, true)
    return postToWebhook(json_payload, configuration.webhook_url)
  }
}
