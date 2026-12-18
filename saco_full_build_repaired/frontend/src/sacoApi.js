import { useEffect, useRef, useCallback } from 'react'

/**
 * useJobSocket - subscribes to /topic/jobs/{jobId} via STOMP over SockJS.
 * Calls onMessage(msg) for every incoming frame.
 * Automatically disconnects on jobId change or unmount.
 *
 * Usage:
 *   const { connected } = useJobSocket(jobId, (msg) => {
 *     console.log(msg.generation, msg.bestFitness)
 *   })
 */
export function useJobSocket(jobId, onMessage) {
  const clientRef = useRef(null)

  const connect = useCallback(() => {
    if (!jobId) return
    // Lazy-load SockJS + STOMP to avoid SSR issues
    import('@stomp/stompjs').then(({ Client }) => {
      import('sockjs-client').then(({ default: SockJS }) => {
        const client = new Client({
          webSocketFactory: () => new SockJS('/ws'),
          onConnect: () => {
            client.subscribe(`/topic/jobs/${jobId}`, (frame) => {
              try {
                const msg = JSON.parse(frame.body)
                onMessage(msg)
              } catch (e) {
                console.warn('SACO WS parse error', e)
              }
            })
          },
          onStompError: (frame) => {
            console.warn('SACO WS error', frame)
          },
        })
        client.activate()
        clientRef.current = client
      })
    })
  }, [jobId, onMessage])

  useEffect(() => {
    connect()
    return () => {
      if (clientRef.current) {
        clientRef.current.deactivate()
        clientRef.current = null
      }
    }
  }, [connect])
}

/**
 * sacoApi - thin fetch wrapper for SACO REST endpoints.
 */
export const sacoApi = {
  async health() {
    const r = await fetch('/api/v1/health')
    return r.json()
  },

  async optimize(tasks, vms, options = {}) {
    const r = await fetch('/api/v1/optimize', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        tasks,
        vms,
        maxGenerations: options.maxGenerations ?? 500,
        populationSize: options.populationSize ?? 100,
        noiseLevel:     options.noiseLevel     ?? 0.10,
        measureRsi:     options.measureRsi     ?? true,
        mode:           options.mode           ?? 'async',
      }),
    })
    return r.json()
  },

  async jobStatus(jobId) {
    const r = await fetch(`/api/v1/jobs/${jobId}`)
    return r.json()
  },

  async jobResult(jobId) {
    const r = await fetch(`/api/v1/jobs/${jobId}/result`)
    return r.json()
  },

  async clusterState() {
    const r = await fetch('/api/v1/cluster/state')
    return r.json()
  },

  async clusterMetrics() {
    const r = await fetch('/api/v1/cluster/metrics')
    return r.json()
  },

  async optimizeNow(generations = 500, population = 100) {
    const r = await fetch(
      `/api/v1/cluster/optimize-now?generations=${generations}&population=${population}`,
      { method: 'POST' }
    )
    return r.json()
  },

  async batchTasks(tasks) {
    const r = await fetch('/api/v1/tasks/batch', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(tasks),
    })
    return r.json()
  },

  async registerNode(node) {
    const r = await fetch('/api/v1/cluster/nodes', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(node),
    })
    return r.json()
  },
}
