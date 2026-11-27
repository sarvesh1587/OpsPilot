import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { BarList, ColumnChart } from './charts'

describe('charts', () => {
  it('describes every value in words for screen readers and shows a legend for two series', () => {
    render(
      <ColumnChart title="Revenue" categories={['Oct', 'Nov']} format={(n) => `₹${n}`}
        series={[{ name: 'Invoiced', color: 'var(--chart-1)', values: [100, 250] }, { name: 'Collected', color: 'var(--chart-2)', values: [50, 0] }]} />,
    )
    expect(screen.getByRole('img')).toHaveAccessibleName('Revenue. Oct: Invoiced ₹100, Collected ₹50; Nov: Invoiced ₹250, Collected ₹0')
    expect(screen.getByText('Collected')).toBeInTheDocument()
  })

  it('prints each value as text and scales bars to the largest', () => {
    const { container } = render(<BarList title="Jobs" rows={[{ label: 'Tara', value: 4, display: '4' }, { label: 'Arjun', value: 1, display: '1' }]} />)
    expect(screen.getByText('4')).toBeInTheDocument()
    const widths = [...container.querySelectorAll('li span span')].map((e) => (e as HTMLElement).style.width)
    expect(widths).toEqual(['100%', '25%'])
  })
})
